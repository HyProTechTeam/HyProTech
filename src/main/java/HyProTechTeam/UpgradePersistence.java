package HyProTechTeam;

import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.item.ItemNodeComponent;
import HyProTechTeam.machine.AreaMachineComponent;
import HyProTechTeam.machine.MachineComponent;
import com.hypixel.hytale.builtin.crafting.component.ProcessingBenchBlock;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.block.BlockModule;
import com.hypixel.hytale.server.core.modules.block.components.ItemContainerBlock;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Preserves upgrade state and inventories across block drops, placement and tier swaps. */
public final class UpgradePersistence {
    public static final String META_ENERGY = "HyProTechEnergyNode";
    public static final String META_ITEM = "HyProTechItemNode";
    public static final String META_MACHINE = "HyProTechMachine";
    public static final String META_AREA_MACHINE = "HyProTechAreaMachine";

    private static final int PENDING_TTL_TICKS = 20;
    private static final int PENDING_DROP_TTL_TICKS = 20 * 60 * 60;
    // Keep pending state separate per world instance; copied positions are stable map keys.
    private static final Map<World, Map<Vector3i, PendingUpgrade>> PENDING = new IdentityHashMap<>();
    private static final Map<World, Long> LAST_CLEANUP = new IdentityHashMap<>();
    private static final Map<World, Map<Vector3i, PendingDrops>> PENDING_DROPS = new IdentityHashMap<>();
    private static final Map<World, Long> LAST_DROP_CLEANUP = new IdentityHashMap<>();

    private UpgradePersistence() {
    }

    /** Recognizes the supported base block IDs as well as their state variants. */
    public static boolean isUpgradeableBlockId(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return false;
        }
        return MachineUpgradeAsset.findForBlockId(blockId) != null;
    }

    public static boolean executeTierTransition(
            World world,
            Vector3i pos,
            MachineUpgradeAsset.TransitionPlan plan) {
        if (world == null || pos == null || plan == null) {
            return false;
        }
        String targetBlockId = plan.getTargetBlockId();
        if (targetBlockId == null || targetBlockId.isEmpty()) {
            return false;
        }
        int targetIndex = BlockType.getAssetMap().getIndex(targetBlockId);
        if (targetIndex == Integer.MIN_VALUE) {
            return false;
        }
        BlockType targetType = BlockType.getAssetMap().getAsset(targetIndex);
        if (targetType == null) {
            return false;
        }

        EnergyNodeComponent oldEnergy = getEnergyNode(world, pos);
        ItemNodeComponent oldItem = getItemNode(world, pos);
        MachineComponent oldMachine = getMachine(world, pos);
        AreaMachineComponent oldAreaMachine = getAreaMachine(world, pos);

        Holder<ChunkStore> protoHolder = targetType.getBlockEntity();
        EnergyNodeComponent nextEnergy = buildPrototypeEnergy(protoHolder, oldEnergy, plan.getTargetTier());
        ItemNodeComponent nextItem = buildPrototypeItem(protoHolder, oldItem, plan.getTargetTier());
        MachineComponent nextMachine = buildPrototypeMachine(protoHolder, oldMachine, plan.getTargetTier());
        AreaMachineComponent nextAreaMachine = buildPrototypeAreaMachine(protoHolder, oldAreaMachine, plan.getTargetTier());

        queueFullBlockSwap(world, pos, targetBlockId, nextEnergy, nextItem, nextMachine, nextAreaMachine);
        return true;
    }

    /** Builds the appropriate tiered block item and attaches serializable node snapshots. */
    public static ItemStack buildDropStack(World world, Vector3i pos, BlockType blockType, String blockId) {
        EnergyNodeComponent energyNode = null;
        ItemNodeComponent itemNode = null;
        MachineComponent machine = null;
        AreaMachineComponent areaMachine = null;

        if (world != null && pos != null) {
            energyNode = getEnergyNode(world, pos);
            itemNode = getItemNode(world, pos);
            areaMachine = getAreaMachine(world, pos);
            if (areaMachine == null) {
                machine = getMachine(world, pos);
            }
        }

        // Prefer the item corresponding to the installed tier; fall back to the block's item.
        String itemId = resolveTieredItemId(blockId);
        if (itemId == null || itemId.isEmpty()) {
            itemId = resolveItemId(blockType, blockId);
        }
        if (itemId == null || itemId.isEmpty()) {
            return null;
        }

        ItemStack stack = new ItemStack(itemId, 1);
        if (world == null || pos == null) {
            return stack;
        }

        // Store detached snapshots so later changes to the live block do not alter the drop.
        EnergyNodeComponent energySnapshot = snapshotEnergyRuntime(energyNode);
        if (energySnapshot != null) {
            stack = stack.withMetadata(META_ENERGY, EnergyNodeComponent.CODEC, energySnapshot);
        }
        if (itemNode != null) {
            stack = stack.withMetadata(META_ITEM, ItemNodeComponent.CODEC, (ItemNodeComponent) itemNode.cloneSerializable());
        }
        if (areaMachine != null) {
            stack = stack.withMetadata(META_AREA_MACHINE, AreaMachineComponent.CODEC, (AreaMachineComponent) areaMachine.cloneSerializable());
        } else if (machine != null) {
            stack = stack.withMetadata(META_MACHINE, MachineComponent.CODEC, (MachineComponent) machine.cloneSerializable());
        }
        return stack;
    }

    public static void queueBlockSwap(
            World world,
            Vector3i pos,
            String newBlockId,
            EnergyNodeComponent energyNode,
            ItemNodeComponent itemNode) {
        queueFullBlockSwap(world, pos, newBlockId, energyNode, itemNode, null, null);
    }

    public static void queueBlockSwapWithContainer(
            World world,
            Vector3i pos,
            String newBlockId,
            EnergyNodeComponent energyNode) {
        queueFullBlockSwap(world, pos, newBlockId, energyNode, null, null, null);
    }

    public static void queueBlockSwapWithBench(
            World world,
            Vector3i pos,
            String newBlockId,
            EnergyNodeComponent energyNode) {
        queueFullBlockSwap(world, pos, newBlockId, energyNode, null, null, null);
    }

    /** Schedules a block replacement on the world thread while carrying node metadata forward. */
    public static void queueFullBlockSwap(
            World world,
            Vector3i pos,
            String newBlockId,
            EnergyNodeComponent energyNode,
            ItemNodeComponent itemNode,
            MachineComponent machine,
            AreaMachineComponent areaMachine) {
        if (world == null || pos == null || newBlockId == null || newBlockId.isEmpty()) {
            return;
        }

        EnergyNodeComponent energyCopy = energyNode == null ? null : (EnergyNodeComponent) energyNode.cloneSerializable();
        ItemNodeComponent itemCopy = itemNode == null ? null : (ItemNodeComponent) itemNode.cloneSerializable();
        MachineComponent machineCopy = machine == null ? null : (MachineComponent) machine.cloneSerializable();
        AreaMachineComponent areaCopy = areaMachine == null ? null : (AreaMachineComponent) areaMachine.cloneSerializable();

        storePendingRaw(world, pos, newBlockId, energyCopy, itemCopy, machineCopy, areaCopy);

        world.execute(() -> {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
            if (accessor == null) {
                return;
            }
            BlockType current = accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
            String currentId = current == null ? null : current.getId();
            if (currentId != null && BlockIdUtil.isIdOrState(currentId, newBlockId)) {
                return;
            }

            List<ItemStack> containerItems = snapshotContainerItems(world, pos.getX(), pos.getY(), pos.getZ());
            List<ItemStack> benchItems = snapshotBenchItems(world, pos.getX(), pos.getY(), pos.getZ());

            clearBlockComponents(world, pos);
            int rotationIndex = BlockAccessor.rotationIndexAt(world, pos.getX(), pos.getY(), pos.getZ());
            setBlockWithRotation(accessor, pos.getX(), pos.getY(), pos.getZ(), newBlockId, rotationIndex);
            applyPendingComponents(world, pos);
            cleanupInvalidChunkReferences(world, pos);

            if (containerItems != null && !containerItems.isEmpty()) {
                restoreContainerItems(world, pos.getX(), pos.getY(), pos.getZ(), containerItems);
            }
            if (benchItems != null && !benchItems.isEmpty()) {
                restoreBenchItems(world, pos.getX(), pos.getY(), pos.getZ(), benchItems);
            }
        });
    }

    public static void storePending(World world, Vector3i pos, String blockId, ItemStack stack) {
        if (world == null || pos == null || stack == null) {
            return;
        }
        EnergyNodeComponent energy = stack.getFromMetadataOrNull(META_ENERGY, EnergyNodeComponent.CODEC);
        ItemNodeComponent item = stack.getFromMetadataOrNull(META_ITEM, ItemNodeComponent.CODEC);
        MachineComponent machine = stack.getFromMetadataOrNull(META_MACHINE, MachineComponent.CODEC);
        AreaMachineComponent areaMachine = stack.getFromMetadataOrNull(META_AREA_MACHINE, AreaMachineComponent.CODEC);
        storePendingRaw(world, pos, blockId, energy, item, machine, areaMachine);
    }

    private static void storePendingRaw(
            World world,
            Vector3i pos,
            String blockId,
            EnergyNodeComponent energy,
            ItemNodeComponent item,
            MachineComponent machine,
            AreaMachineComponent areaMachine) {
        if (energy == null && item == null && machine == null && areaMachine == null) {
            return;
        }
        PendingUpgrade pending = new PendingUpgrade(blockId, energy, item, machine, areaMachine, world.getTick());
        synchronized (PENDING) {
            PENDING.computeIfAbsent(world, key -> new HashMap<>())
                    .put(new Vector3i(pos), pending);
        }
    }

    public static boolean applyEnergyUpgrade(
            World world,
            int x,
            int y,
            int z,
            EnergyNodeComponent node) {
        if (world == null || node == null) {
            return false;
        }
        PendingUpgrade pending = getPending(world, x, y, z);
        if (pending == null || pending.energy == null) {
            return false;
        }
        if (isExpired(world, pending)) {
            removePending(world, x, y, z);
            return false;
        }
        if (pending.blockId != null && !blockIdMatches(world, x, y, z, pending.blockId)) {
            return false;
        }

        if (applyEnergy(node, pending.energy)) {
            pending.energy = null;
            if (pending.isEmpty()) {
                removePending(world, x, y, z);
            }
            return true;
        }
        return false;
    }

    public static boolean applyItemUpgrade(
            World world,
            int x,
            int y,
            int z,
            ItemNodeComponent node) {
        if (world == null || node == null) {
            return false;
        }
        PendingUpgrade pending = getPending(world, x, y, z);
        if (pending == null || pending.item == null) {
            return false;
        }
        if (isExpired(world, pending)) {
            removePending(world, x, y, z);
            return false;
        }
        if (pending.blockId != null && !blockIdMatches(world, x, y, z, pending.blockId)) {
            return false;
        }

        node.applyFrom(pending.item);
        pending.item = null;
        if (pending.isEmpty()) {
            removePending(world, x, y, z);
        }
        return true;
    }

    public static boolean applyMachineUpgrade(
            World world,
            int x,
            int y,
            int z,
            MachineComponent node) {
        if (world == null || node == null) {
            return false;
        }
        PendingUpgrade pending = getPending(world, x, y, z);
        if (pending == null || pending.machine == null) {
            return false;
        }
        if (isExpired(world, pending)) {
            removePending(world, x, y, z);
            return false;
        }
        if (pending.blockId != null && !blockIdMatches(world, x, y, z, pending.blockId)) {
            return false;
        }

        if (applyMachine(node, pending.machine)) {
            pending.machine = null;
            if (pending.isEmpty()) {
                removePending(world, x, y, z);
            }
            return true;
        }
        return false;
    }

    public static boolean applyAreaMachineUpgrade(
            World world,
            int x,
            int y,
            int z,
            AreaMachineComponent node) {
        if (world == null || node == null) {
            return false;
        }
        PendingUpgrade pending = getPending(world, x, y, z);
        if (pending == null || pending.areaMachine == null) {
            return false;
        }
        if (isExpired(world, pending)) {
            removePending(world, x, y, z);
            return false;
        }
        if (pending.blockId != null && !blockIdMatches(world, x, y, z, pending.blockId)) {
            return false;
        }

        if (applyAreaMachine(node, pending.areaMachine)) {
            pending.areaMachine = null;
            if (pending.isEmpty()) {
                removePending(world, x, y, z);
            }
            return true;
        }
        return false;
    }

    private static EnergyNodeComponent buildPrototypeEnergy(
            Holder<ChunkStore> protoHolder,
            EnergyNodeComponent oldEnergy,
            int targetTier) {
        EnergyNodeComponent proto = (protoHolder != null && HyProTechComponents.ENERGY != null)
                ? protoHolder.getComponent(HyProTechComponents.ENERGY)
                : null;
        if (proto == null && oldEnergy == null) {
            return null;
        }
        EnergyNodeComponent result = proto != null
                ? (EnergyNodeComponent) proto.cloneSerializable()
                : (EnergyNodeComponent) oldEnergy.cloneSerializable();

        if (result.getNodeType() == EnergyNodeComponent.NodeType.CABLE) {
            result.setCableTier(Math.max(0, targetTier));
        }

        if (oldEnergy != null) {
            int maxCap = result.getCapacity();
            int clampedEnergy = maxCap > 0
                    ? Math.min(oldEnergy.getEnergy(), maxCap)
                    : oldEnergy.getEnergy();
            result.setEnergy(Math.max(0, clampedEnergy));
            result.setInputMask(oldEnergy.getInputMask());
            result.setOutputMask(oldEnergy.getOutputMask());
            result.setCableColor(oldEnergy.getCableColor());
            result.setEnabled(oldEnergy.isEnabled());
            int maxProg = result.getProgressMax();
            result.setProgress(maxProg > 0 ? Math.min(oldEnergy.getProgress(), maxProg) : oldEnergy.getProgress());
        }
        return result;
    }

    private static ItemNodeComponent buildPrototypeItem(
            Holder<ChunkStore> protoHolder,
            ItemNodeComponent oldItem,
            int targetTier) {
        ItemNodeComponent proto = (protoHolder != null && HyProTechComponents.ITEM != null)
                ? protoHolder.getComponent(HyProTechComponents.ITEM)
                : null;
        if (proto == null && oldItem == null) {
            return null;
        }
        ItemNodeComponent result = proto != null
                ? (ItemNodeComponent) proto.cloneSerializable()
                : (ItemNodeComponent) oldItem.cloneSerializable();

        if (oldItem != null) {
            result.applyFrom(oldItem);
            if (proto != null && proto.getMaxTransfer() > 0) {
                result.setMaxTransfer(proto.getMaxTransfer());
            }
        }
        result.setCableTier(Math.max(0, targetTier));
        return result;
    }

    private static MachineComponent buildPrototypeMachine(
            Holder<ChunkStore> protoHolder,
            MachineComponent oldMachine,
            int targetTier) {
        if (HyProTechComponents.AREA_MACHINE != null && protoHolder != null
                && protoHolder.getComponent(HyProTechComponents.AREA_MACHINE) != null) {
            return null;
        }
        MachineComponent proto = (protoHolder != null && HyProTechComponents.MACHINE != null)
                ? protoHolder.getComponent(HyProTechComponents.MACHINE)
                : null;
        if (proto == null && oldMachine == null) {
            return null;
        }
        MachineComponent result = proto != null
                ? (MachineComponent) proto.cloneSerializable()
                : (MachineComponent) oldMachine.cloneSerializable();

        result.setTier(targetTier);
        if (oldMachine != null) {
            if (result.getMachineId().isEmpty()) {
                result.setMachineId(oldMachine.getMachineId());
            }
            int maxProg = result.getProgressMax();
            result.setProgress(maxProg > 0 ? Math.min(oldMachine.getProgress(), maxProg) : oldMachine.getProgress());
            result.setEnabled(oldMachine.isEnabled());
        }
        return result;
    }

    private static AreaMachineComponent buildPrototypeAreaMachine(
            Holder<ChunkStore> protoHolder,
            AreaMachineComponent oldAreaMachine,
            int targetTier) {
        AreaMachineComponent proto = (protoHolder != null && HyProTechComponents.AREA_MACHINE != null)
                ? protoHolder.getComponent(HyProTechComponents.AREA_MACHINE)
                : null;
        if (proto == null && oldAreaMachine == null) {
            return null;
        }
        AreaMachineComponent result = proto != null
                ? (AreaMachineComponent) proto.cloneSerializable()
                : (AreaMachineComponent) oldAreaMachine.cloneSerializable();

        result.setTier(targetTier);
        if (oldAreaMachine != null) {
            if (result.getMachineId().isEmpty()) {
                result.setMachineId(oldAreaMachine.getMachineId());
            }
            int maxProg = result.getProgressMax();
            result.setProgress(maxProg > 0 ? Math.min(oldAreaMachine.getProgress(), maxProg) : oldAreaMachine.getProgress());
            result.setEnabled(oldAreaMachine.isEnabled());
            result.setAreaWidth(oldAreaMachine.getAreaWidth());
            result.setAreaDepth(oldAreaMachine.getAreaDepth());
            result.setAreaVisible(oldAreaMachine.isAreaVisible());
            result.setReplaceMinedBlocks(oldAreaMachine.isReplaceMinedBlocks());
        }
        return result;
    }

    private static String resolveTieredItemId(String blockId) {
        MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
        if (asset == null) {
            return null;
        }
        int tier = asset.resolveTierFromBlockId(blockId);
        if (tier < 0) {
            return null;
        }
        return asset.resolveBlockIdForTier(tier);
    }

    private static String resolveItemId(BlockType blockType, String blockId) {
        Item item = blockType == null ? null : blockType.getItem();
        if (item != null && item.getId() != null && !item.getId().isEmpty()) {
            return item.getId();
        }
        return MachineUpgradeAsset.extractCleanBlockId(blockId);
    }

    private static EnergyNodeComponent getEnergyNode(World world, Vector3i pos) {
        if (world == null || pos == null || HyProTechComponents.ENERGY == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.ENERGY);
    }

    private static ItemNodeComponent getItemNode(World world, Vector3i pos) {
        if (world == null || pos == null || HyProTechComponents.ITEM == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.ITEM);
    }

    private static MachineComponent getMachine(World world, Vector3i pos) {
        if (world == null || pos == null || HyProTechComponents.MACHINE == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.MACHINE);
    }

    private static AreaMachineComponent getAreaMachine(World world, Vector3i pos) {
        if (world == null || pos == null || HyProTechComponents.AREA_MACHINE == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.AREA_MACHINE);
    }

    private static EnergyNodeComponent snapshotEnergyRuntime(EnergyNodeComponent node) {
        if (node == null) {
            return null;
        }
        EnergyNodeComponent snapshot = new EnergyNodeComponent();
        snapshot.setNodeType(node.getNodeType());
        snapshot.setEnergy(node.getEnergy());
        snapshot.setInputMask(node.getInputMask());
        snapshot.setOutputMask(node.getOutputMask());
        snapshot.setCableColor(node.getCableColor());
        snapshot.setEnabled(node.isEnabled());
        return snapshot;
    }

    private static boolean applyEnergy(EnergyNodeComponent target, EnergyNodeComponent snapshot) {
        if (target == null || snapshot == null) {
            return false;
        }
        if (snapshot.getCapacity() > 0) {
            target.setCapacity(snapshot.getCapacity());
        }
        if (snapshot.getMaxTransfer() > 0) {
            target.setMaxTransfer(snapshot.getMaxTransfer());
        }
        if (snapshot.getGeneration() > 0) {
            target.setGeneration(snapshot.getGeneration());
        }
        if (snapshot.getConsumption() > 0) {
            target.setConsumption(snapshot.getConsumption());
        }
        if (snapshot.getFurnaceBaseConsumption() > 0) {
            target.setFurnaceBaseConsumption(snapshot.getFurnaceBaseConsumption());
        }
        if (snapshot.getProgressMax() > 0) {
            target.setProgressMax(snapshot.getProgressMax());
        }
        int cap = target.getCapacity();
        target.setEnergy(cap > 0 ? Math.min(snapshot.getEnergy(), cap) : snapshot.getEnergy());
        int maxProg = target.getProgressMax();
        target.setProgress(maxProg > 0 ? Math.min(snapshot.getProgress(), maxProg) : snapshot.getProgress());
        target.setInputMask(snapshot.getInputMask());
        target.setOutputMask(snapshot.getOutputMask());
        target.setCableColor(snapshot.getCableColor());
        target.setEnabled(snapshot.isEnabled());
        return true;
    }

    private static boolean applyMachine(MachineComponent target, MachineComponent snapshot) {
        if (target == null || snapshot == null) {
            return false;
        }
        if (target.getMachineId().isEmpty() && !snapshot.getMachineId().isEmpty()) {
            target.setMachineId(snapshot.getMachineId());
        }
        if (snapshot.getTier() > 0) {
            target.setTier(snapshot.getTier());
        }
        int maxProg = target.getProgressMax();
        target.setProgress(maxProg > 0 ? Math.min(snapshot.getProgress(), maxProg) : snapshot.getProgress());
        target.setEnabled(snapshot.isEnabled());
        return true;
    }

    private static boolean applyAreaMachine(AreaMachineComponent target, AreaMachineComponent snapshot) {
        if (target == null || snapshot == null) {
            return false;
        }
        if (target.getMachineId().isEmpty() && !snapshot.getMachineId().isEmpty()) {
            target.setMachineId(snapshot.getMachineId());
        }
        if (snapshot.getTier() > 0) {
            target.setTier(snapshot.getTier());
        }
        int maxProg = target.getProgressMax();
        target.setProgress(maxProg > 0 ? Math.min(snapshot.getProgress(), maxProg) : snapshot.getProgress());
        target.setEnabled(snapshot.isEnabled());
        if (snapshot.getAreaWidth() > 0) {
            target.setAreaWidth(snapshot.getAreaWidth());
        }
        if (snapshot.getAreaDepth() > 0) {
            target.setAreaDepth(snapshot.getAreaDepth());
        }
        target.setAreaVisible(snapshot.isAreaVisible());
        target.setReplaceMinedBlocks(snapshot.isReplaceMinedBlocks());
        return true;
    }

    /** Schedules a break using inventories captured at execution time. */
    public static void queueBreakAndDrop(World world, Vector3i pos, BlockType expectedType, ItemStack drop) {
        queueBreakAndDrop(world, pos, expectedType, drop, null);
    }

    /** Collects machine and block-container contents before their components disappear. */
    public static List<ItemStack> snapshotBreakDrops(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return List.of();
        }
        List<ItemStack> drops = new ArrayList<>();
        List<ItemStack> blockDrops = snapshotContainerItems(world, pos.getX(), pos.getY(), pos.getZ());
        if (blockDrops != null && !blockDrops.isEmpty()) {
            drops.addAll(blockDrops);
        }
        List<ItemStack> benchDrops = snapshotBenchItems(world, pos.getX(), pos.getY(), pos.getZ());
        if (benchDrops != null && !benchDrops.isEmpty()) {
            drops.addAll(benchDrops);
        }
        return drops;
    }

    /** Breaks the expected block on the world thread and spawns its item and contents. */
    public static void queueBreakAndDrop(
            World world,
            Vector3i pos,
            BlockType expectedType,
            ItemStack drop,
            List<ItemStack> precomputedDrops) {
        if (world == null || pos == null || drop == null) {
            return;
        }
        final List<ItemStack> finalDrops = precomputedDrops == null ? null : new ArrayList<>(precomputedDrops);
        world.execute(() -> {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
            if (accessor == null) {
                return;
            }
            // Refuse to remove a different nonempty block if the position changed in the meantime.
            BlockType actual = accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
            if (expectedType != null && !sameBlockId(actual, expectedType)) {
                if (actual != null && actual != BlockType.EMPTY) {
                    return;
                }
            }
            List<ItemStack> drops = finalDrops;
            if (drops == null || drops.isEmpty()) {
                drops = snapshotBreakDrops(world, pos);
            }
            if (actual != null && actual != BlockType.EMPTY) {
                accessor.setBlock(pos.getX(), pos.getY(), pos.getZ(), BlockType.EMPTY);
            }
            clearBlockComponents(world, pos);
            cleanupInvalidChunkReferences(world, pos);
            spawnDrop(world, drop, pos);
            spawnDropsAt(world, drops, pos);
        });
    }

    /** Retains nonempty inventory stacks temporarily for the matching block-break event. */
    public static void cacheBreakDrops(World world, Vector3i pos, List<ItemStack> drops) {
        if (world == null || pos == null || drops == null || drops.isEmpty()) {
            return;
        }
        List<ItemStack> filtered = new ArrayList<>();
        for (ItemStack stack : drops) {
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            filtered.add(stack);
        }
        if (filtered.isEmpty()) {
            return;
        }
        long tick = world.getTick();
        synchronized (PENDING_DROPS) {
            cleanupDropCache(world, tick);
            PENDING_DROPS.computeIfAbsent(world, key -> new HashMap<>())
                    .put(new Vector3i(pos), new PendingDrops(tick, filtered));
        }
    }

    /** Snapshots both machine containers, clearing stale cached drops when they are empty. */
    public static void cacheBreakDropsFromContainers(
            World world,
            Vector3i pos,
            ItemContainer input,
            ItemContainer output) {
        if (world == null || pos == null) {
            return;
        }
        List<ItemStack> stacks = new ArrayList<>();
        collectContainerStacks(input, stacks);
        collectContainerStacks(output, stacks);
        if (stacks.isEmpty()) {
            clearBreakDrops(world, pos);
            return;
        }
        cacheBreakDrops(world, pos, stacks);
    }

    /** Discards any cached inventory drops for this location. */
    public static void clearBreakDrops(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return;
        }
        synchronized (PENDING_DROPS) {
            Map<Vector3i, PendingDrops> byPos = PENDING_DROPS.get(world);
            if (byPos == null || byPos.isEmpty()) {
                return;
            }
            byPos.remove(new Vector3i(pos));
            if (byPos.isEmpty()) {
                PENDING_DROPS.remove(world);
            }
        }
    }

    /** Removes and returns unexpired cached drops, so the same contents cannot be consumed twice. */
    public static List<ItemStack> consumeBreakDrops(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return null;
        }
        long tick = world.getTick();
        synchronized (PENDING_DROPS) {
            cleanupDropCache(world, tick);
            Map<Vector3i, PendingDrops> byPos = PENDING_DROPS.get(world);
            if (byPos == null || byPos.isEmpty()) {
                return null;
            }
            PendingDrops pending = byPos.remove(new Vector3i(pos));
            if (byPos.isEmpty()) {
                PENDING_DROPS.remove(world);
            }
            if (pending == null || tick - pending.createdTick > PENDING_DROP_TTL_TICKS) {
                return null;
            }
            return pending.drops;
        }
    }

    /** Finds the first world with a loaded position matching the optional expected block type. */
    public static World findWorld(Vector3i pos, BlockType expectedType) {
        if (pos == null) {
            return null;
        }
        Universe universe = Universe.get();
        if (universe == null) {
            return null;
        }
        for (World world : universe.getWorlds().values()) {
            if (world == null) {
                continue;
            }
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
            if (accessor == null) {
                continue;
            }
            if (expectedType != null) {
                BlockType actual = accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
                if (!sameBlockId(actual, expectedType)) {
                    continue;
                }
            }
            return world;
        }
        return null;
    }

    /** Spawns a single item entity at the center of the broken block. */
    private static void spawnDrop(World world, ItemStack stack, Vector3i pos) {
        Store<EntityStore> store = world.getEntityStore().getStore();
        Vector3d position = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Rotation3f dropRotation = new Rotation3f(0f, 0.1f, 0f);
        Holder<EntityStore>[] holders = ItemComponent.generateItemDrops(
                store,
                List.of(stack),
                position,
                dropRotation);
        store.addEntities(holders, AddReason.SPAWN);
    }

    /** Filters empty stacks and spawns the remaining inventory contents at the block position. */
    public static void spawnDropsAt(World world, List<ItemStack> stacks, Vector3i pos) {
        if (world == null || pos == null || stacks == null || stacks.isEmpty()) {
            return;
        }
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            drops.add(stack);
        }
        if (drops.isEmpty()) {
            return;
        }
        Store<EntityStore> store = world.getEntityStore().getStore();
        Vector3d position = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Rotation3f dropRotation = new Rotation3f(0f, 0.1f, 0f);
        Holder<EntityStore>[] holders = ItemComponent.generateItemDrops(
                store,
                drops,
                position,
                dropRotation);
        store.addEntities(holders, AddReason.SPAWN);
    }

    /** Copies nonempty stacks, including their metadata, into a drop list. */
    private static void collectContainerStacks(ItemContainer container, List<ItemStack> out) {
        if (container == null || out == null) {
            return;
        }
        short capacity = container.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            out.add(new ItemStack(stack.getItemId(), stack.getQuantity(), stack.getMetadata()));
        }
    }

    /** Resolves a block asset and installs it with the previous block's rotation. */
    private static void setBlockWithRotation(
            BlockAccessor accessor,
            int x,
            int y,
            int z,
            String blockId,
            int rotationIndex) {
        if (accessor == null || blockId == null || blockId.isEmpty()) {
            return;
        }
        int blockIndex = BlockType.getAssetMap().getIndex(blockId);
        if (blockIndex == Integer.MIN_VALUE) {
            return;
        }
        BlockType blockType = BlockType.getAssetMap().getAsset(blockIndex);
        if (blockType == null) {
            return;
        }
        accessor.setBlock(x, y, z, blockIndex, blockType, rotationIndex, 0, 0);
    }

    /** Reads the pending entry for a world and block position under the map lock. */
    private static PendingUpgrade getPending(World world, int x, int y, int z) {
        synchronized (PENDING) {
            Map<Vector3i, PendingUpgrade> byPos = PENDING.get(world);
            if (byPos == null) {
                return null;
            }
            return byPos.get(new Vector3i(x, y, z));
        }
    }

    /** Removes a pending entry and its world map when no entries remain. */
    private static void removePending(World world, int x, int y, int z) {
        synchronized (PENDING) {
            Map<Vector3i, PendingUpgrade> byPos = PENDING.get(world);
            if (byPos == null) {
                return;
            }
            byPos.remove(new Vector3i(x, y, z));
            if (byPos.isEmpty()) {
                PENDING.remove(world);
            }
        }
    }

    /** Limits how long placement metadata can be reused after it was queued. */
    private static boolean isExpired(World world, PendingUpgrade pending) {
        long tick = world.getTick();
        return tick - pending.createdTick > PENDING_TTL_TICKS;
    }

    /** Detaches the old entity reference or holder before replacing the block. */
    private static void clearBlockComponents(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        BlockComponentCompat.ChunkView blockComponents = BlockComponentCompat.ChunkView.of(world, chunkIndex);
        if (blockComponents == null) {
            return;
        }
        int blockIndex = BlockComponentCompat.index(
                ChunkUtil.localCoordinate((long) pos.getX()),
                pos.getY(),
                ChunkUtil.localCoordinate((long) pos.getZ()));
        blockComponents.removeAllBlockComponents(blockIndex);
    }

    /** Cleans invalid component references in the chunk containing this position. */
    public static void cleanupInvalidChunkReferences(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        cleanupInvalidChunkReferences(world, chunkIndex);
    }

    /** Collects invalid references before removing them, avoiding mutation during iteration. */
    public static void cleanupInvalidChunkReferences(World world, long chunkIndex) {
        BlockComponentCompat.removeInvalidReferences(world, chunkIndex);
    }

    /** Installs pending components into an existing entity or a newly created chunk holder. */
    private static void applyPendingComponents(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return;
        }
        PendingUpgrade pending = getPending(world, pos.getX(), pos.getY(), pos.getZ());
        if (pending == null) {
            return;
        }
        if (isExpired(world, pending)) {
            removePending(world, pos.getX(), pos.getY(), pos.getZ());
            return;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        BlockComponentCompat.ChunkView blockComponents = BlockComponentCompat.ChunkView.of(world, chunkIndex);
        if (blockComponents == null) {
            return;
        }
        int blockIndex = BlockComponentCompat.index(
                ChunkUtil.localCoordinate((long) pos.getX()),
                pos.getY(),
                ChunkUtil.localCoordinate((long) pos.getZ()));
        boolean changed = false;
        if (pending.energy != null && HyProTechComponents.ENERGY != null) {
            changed |= blockComponents.putComponent(blockIndex, HyProTechComponents.ENERGY, pending.energy);
            pending.energy = null;
        }
        if (pending.item != null && HyProTechComponents.ITEM != null) {
            changed |= blockComponents.putComponent(blockIndex, HyProTechComponents.ITEM, pending.item);
            pending.item = null;
        }
        if (pending.machine != null && HyProTechComponents.MACHINE != null) {
            changed |= blockComponents.putComponent(blockIndex, HyProTechComponents.MACHINE, pending.machine);
            pending.machine = null;
        }
        if (pending.areaMachine != null && HyProTechComponents.AREA_MACHINE != null) {
            changed |= blockComponents.putComponent(blockIndex, HyProTechComponents.AREA_MACHINE, pending.areaMachine);
            pending.areaMachine = null;
        }
        if (changed) {
            blockComponents.markNeedsSaving(blockIndex);
        }
        if (pending.isEmpty()) {
            removePending(world, pos.getX(), pos.getY(), pos.getZ());
        }
    }

    /** Checks the loaded block against the expected ID, accepting its state variants. */
    private static boolean blockIdMatches(World world, int x, int y, int z, String expectedId) {
        if (expectedId == null) {
            return true;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return false;
        }
        BlockType actual = accessor.getBlockType(x, y, z);
        if (actual == null || actual.getId() == null) {
            return false;
        }
        return BlockIdUtil.isIdOrState(actual.getId(), expectedId);
    }

    /** Compares block types by ID, including state variants. */
    private static boolean sameBlockId(BlockType actual, BlockType expected) {
        if (actual == null || expected == null) {
            return false;
        }
        String actualId = actual.getId();
        String expectedId = expected.getId();
        if (actualId == null || expectedId == null) {
            return false;
        }
        return actualId.equalsIgnoreCase(expectedId) || BlockIdUtil.isIdOrState(actualId, expectedId);
    }

    /** Retrieves a container component only when the corresponding chunk is loaded. */
    private static ItemContainerBlock getItemContainerState(World world, int x, int y, int z) {
        if (world == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        return BlockModule.get().getComponent(
                ItemContainerBlock.getComponentType(),
                world,
                x,
                y,
                z);
    }

    /** Retrieves a processing-bench component from a loaded chunk. */
    private static ProcessingBenchBlock getProcessingBenchState(World world, int x, int y, int z) {
        if (world == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        return BlockModule.get().getComponent(
                ProcessingBenchBlock.getComponentType(),
                world,
                x,
                y,
                z);
    }

    /** Copies container slots, retaining null placeholders so occupied slot indexes survive. */
    private static List<ItemStack> snapshotContainerItems(World world, int x, int y, int z) {
        ItemContainerBlock state = getItemContainerState(world, x, y, z);
        ItemContainer container = state == null ? null : state.getItemContainer();
        if (container == null) {
            return null;
        }
        short capacity = container.getCapacity();
        List<ItemStack> items = new ArrayList<>(capacity);
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                items.add(null);
                continue;
            }
            items.add(new ItemStack(stack.getItemId(), stack.getQuantity(), stack.getMetadata()));
        }
        return items;
    }

    /** Restores saved container slots up to the new container's capacity. */
    private static void restoreContainerItems(World world, int x, int y, int z, List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        ItemContainerBlock state = getItemContainerState(world, x, y, z);
        ItemContainer container = state == null ? null : state.getItemContainer();
        if (container == null) {
            return;
        }
        short capacity = container.getCapacity();
        int count = Math.min(items.size(), capacity);
        for (short slot = 0; slot < count; slot++) {
            ItemStack stack = items.get(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            placeStackIntoSlot(container, slot, stack);
        }
    }

    /** Copies processing-bench slots and preserves their positions. */
    private static List<ItemStack> snapshotBenchItems(World world, int x, int y, int z) {
        ProcessingBenchBlock state = getProcessingBenchState(world, x, y, z);
        ItemContainer container = state == null ? null : state.getItemContainer();
        if (container == null) {
            return null;
        }
        short capacity = container.getCapacity();
        List<ItemStack> items = new ArrayList<>(capacity);
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                items.add(null);
                continue;
            }
            items.add(new ItemStack(stack.getItemId(), stack.getQuantity(), stack.getMetadata()));
        }
        return items;
    }

    /** Restores saved bench slots up to the replacement bench's capacity. */
    private static void restoreBenchItems(World world, int x, int y, int z, List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        ProcessingBenchBlock state = getProcessingBenchState(world, x, y, z);
        ItemContainer container = state == null ? null : state.getItemContainer();
        if (container == null) {
            return;
        }
        short capacity = container.getCapacity();
        int count = Math.min(items.size(), capacity);
        for (short slot = 0; slot < count; slot++) {
            ItemStack stack = items.get(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            placeStackIntoSlot(container, slot, stack);
        }
    }

    /** Metadata awaiting component initialization, keyed externally by world and position. */
    private static final class PendingUpgrade {
        private final String blockId;
        private final long createdTick;
        private EnergyNodeComponent energy;
        private ItemNodeComponent item;
        private MachineComponent machine;
        private AreaMachineComponent areaMachine;

        private PendingUpgrade(
                String blockId,
                EnergyNodeComponent energy,
                ItemNodeComponent item,
                MachineComponent machine,
                AreaMachineComponent areaMachine,
                long createdTick) {
            this.blockId = blockId;
            this.energy = energy;
            this.item = item;
            this.machine = machine;
            this.areaMachine = areaMachine;
            this.createdTick = createdTick;
        }

        private boolean isEmpty() {
            return energy == null && item == null && machine == null && areaMachine == null;
        }
    }

    /** Inventory drops retained until consumed or expired. */
    private static final class PendingDrops {
        private final long createdTick;
        private final List<ItemStack> drops;

        private PendingDrops(long createdTick, List<ItemStack> drops) {
            this.createdTick = createdTick;
            this.drops = drops == null ? List.of() : drops;
        }
    }

    /** Replaces the original slot when possible, falling back to general container insertion. */
    private static void placeStackIntoSlot(ItemContainer container, short slot, ItemStack stack) {
        if (container == null || stack == null || ItemStack.isEmpty(stack)) {
            return;
        }
        ItemStack existing = container.getItemStack(slot);
        if (existing != null && !ItemStack.isEmpty(existing)) {
            int quantity = existing.getQuantity();
            if (quantity > 0) {
                container.removeItemStackFromSlot(slot, existing, quantity);
            }
        }
        if (!container.canAddItemStackToSlot(slot, stack, false, false)) {
            container.addItemStack(stack);
            return;
        }
        container.addItemStackToSlot(slot, stack);
    }

    /** Removes expired upgrade entries at most once per world tick. */
    public static void cleanupExpired(World world) {
        if (world == null) {
            return;
        }
        long tick = world.getTick();
        synchronized (PENDING) {
            Long lastTick = LAST_CLEANUP.get(world);
            if (lastTick != null && lastTick == tick) {
                return;
            }
            LAST_CLEANUP.put(world, tick);
            Map<Vector3i, PendingUpgrade> byPos = PENDING.get(world);
            if (byPos == null || byPos.isEmpty()) {
                return;
            }
            byPos.entrySet().removeIf(entry -> tick - entry.getValue().createdTick > PENDING_TTL_TICKS);
            if (byPos.isEmpty()) {
                PENDING.remove(world);
            }
        }
    }

    /** Prunes expired cached drops at most once per tick while the caller holds the drop lock. */
    private static void cleanupDropCache(World world, long tick) {
        if (world == null) {
            return;
        }
        Long lastTick = LAST_DROP_CLEANUP.get(world);
        if (lastTick != null && lastTick == tick) {
            return;
        }
        LAST_DROP_CLEANUP.put(world, tick);
        Map<Vector3i, PendingDrops> byPos = PENDING_DROPS.get(world);
        if (byPos == null || byPos.isEmpty()) {
            return;
        }
        byPos.entrySet().removeIf(entry -> tick - entry.getValue().createdTick > PENDING_DROP_TTL_TICKS);
        if (byPos.isEmpty()) {
            PENDING_DROPS.remove(world);
        }
    }
}
