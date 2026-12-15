package HyProTechTeam.machine;

import HyProTechTeam.BlockIdUtil;
import HyProTechTeam.HyProTechComponents;
import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergySide;
import com.doctorreborn.hytale.api.energy.v1.EnergyStorage;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.MaterialQuantity;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Implements the ore crusher's tier settings, energy use, and processing cycle. */
public final class OreCrusherMachine extends MasterMachine {
    public static final String ID = "HyProTech:ore_crusher";

    private static final short INPUT_SLOT = 0;
    private static final short OUTPUT_SLOT_START = 1;
    private static final int OUTPUT_SLOT_COUNT = OreCrusherConfig.OUTPUT_SLOT_COUNT;
    private static final int DEFAULT_PROCESSING_TICKS = 200;
    private static final int DEFAULT_CAPACITY = 10000;
    private static final int DEFAULT_MAX_TRANSFER = 1000;
    private static final int DEFAULT_CONSUMPTION = 40;

    /** Returns the registry ID for this machine definition. */
    @Override
    public String id() {
        return ID;
    }

    /** Accepts the machine's base, tiered, and state block IDs. */
    @Override
    public boolean matchesBlockId(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return false;
        }
        MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
        if (asset != null && HyProTechIds.BLOCK_ORE_CRUSHER.equalsIgnoreCase(asset.getBaseBlockId())) {
            return true;
        }
        String cleanId = MachineUpgradeAsset.extractCleanBlockId(blockId);
        if (cleanId != null && HyProTechIds.BLOCK_ORE_CRUSHER.equalsIgnoreCase(cleanId)) {
            return true;
        }
        return BlockIdUtil.isIdOrState(blockId, HyProTechIds.BLOCK_ORE_CRUSHER);
    }

    /** Creates machine state at tier 0 using the base block prototype when available. */
    @Override
    public MachineComponent createMachineComponent() {
        MachineComponent component = new MachineComponent();
        component.setMachineId(ID);
        component.setTier(0);

        int progressMax = DEFAULT_PROCESSING_TICKS;
        BlockType baseType = resolveBlockTypeById(HyProTechIds.BLOCK_ORE_CRUSHER);
        if (baseType != null && baseType.getBlockEntity() != null && HyProTechComponents.MACHINE != null) {
            MachineComponent proto = baseType.getBlockEntity().getComponent(HyProTechComponents.MACHINE);
            if (proto != null && proto.getProgressMax() > 0) {
                return (MachineComponent) proto.cloneSerializable();
            }
        }
        component.setProgressMax(progressMax);
        return component;
    }

    /** Creates the initial machine energy node using the base block prototype when available. */
    @Override
    public EnergyNodeComponent createEnergyNode() {
        EnergyNodeComponent node = new EnergyNodeComponent();
        node.setNodeType(EnergyNodeComponent.NodeType.MACHINE);
        node.setInputMask(EnergySide.ALL_MASK);
        node.setOutputMask(EnergySide.ALL_MASK);

        int capacity = DEFAULT_CAPACITY;
        int maxTransfer = DEFAULT_MAX_TRANSFER;
        int consumption = DEFAULT_CONSUMPTION;

        BlockType baseType = resolveBlockTypeById(HyProTechIds.BLOCK_ORE_CRUSHER);
        if (baseType != null && baseType.getBlockEntity() != null && HyProTechComponents.ENERGY != null) {
            EnergyNodeComponent proto = baseType.getBlockEntity().getComponent(HyProTechComponents.ENERGY);
            if (proto != null) {
                if (proto.getCapacity() > 0) {
                    capacity = proto.getCapacity();
                }
                if (proto.getMaxTransfer() > 0) {
                    maxTransfer = proto.getMaxTransfer();
                }
                if (proto.getConsumption() > 0) {
                    consumption = proto.getConsumption();
                }
            }
        }

        node.setCapacity(capacity);
        node.setMaxTransfer(maxTransfer);
        node.setConsumption(consumption);
        return node;
    }

    /** Reconciles the machine and energy node with safe non-zero defaults. */
    @Override
    public void configureDefaults(MachineComponent machine, EnergyNodeComponent energy) {
        super.configureDefaults(machine, energy);
        if (machine == null || energy == null) {
            return;
        }
        if (machine.getMachineId() == null || machine.getMachineId().isEmpty()) {
            machine.setMachineId(ID);
        }
        if (machine.getProgressMax() <= 0) {
            machine.setProgressMax(DEFAULT_PROCESSING_TICKS);
        }
        if (machine.getProgress() > machine.getProgressMax()) {
            machine.setProgress(0);
        }
        if (energy.getCapacity() <= 0) {
            energy.setCapacity(DEFAULT_CAPACITY);
        }
        if (energy.getEnergy() > energy.getCapacity()) {
            energy.setEnergy(energy.getCapacity());
        }
        if (energy.getMaxTransfer() <= 0) {
            energy.setMaxTransfer(DEFAULT_MAX_TRANSFER);
        }
        if (energy.getConsumption() <= 0) {
            energy.setConsumption(DEFAULT_CONSUMPTION);
        }
    }

    /** Validates input and output space, consumes energy, and advances one processing tick. */
    @Override
    public boolean tick(MachineContext context, float deltaSeconds) {
        if (context == null) {
            return false;
        }
        MachineComponent machine = context.getMachine();
        EnergyNodeComponent energy = context.getEnergyNode();
        if (machine == null || energy == null) {
            return false;
        }

        int beforeProgress = machine.getProgress();
        int beforeProgressMax = machine.getProgressMax();
        int beforeTier = machine.getTier();
        int beforeCapacity = energy.getCapacity();
        int beforeConsumption = energy.getConsumption();
        int beforeMaxTransfer = energy.getMaxTransfer();

        //configureDefaults(machine, energy);

        BlockType originBlockType = resolveLoadedBlockType(
                context.getWorld(),
                context.getX(),
                context.getY(),
                context.getZ());
        if (originBlockType != null) {
            applyPrototypeStats(originBlockType, machine, energy);
        }

        boolean changed = beforeProgress != machine.getProgress()
                || beforeProgressMax != machine.getProgressMax()
                || beforeTier != machine.getTier()
                || beforeCapacity != energy.getCapacity()
                || beforeConsumption != energy.getConsumption()
                || beforeMaxTransfer != energy.getMaxTransfer();

        if (!machine.isEnabled()) {
            if (machine.getProgress() != 0) {
                machine.setProgress(0);
                changed = true;
            }
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        ItemContainer container = context.getItemContainer();
        if (container == null || container.getCapacity() <= INPUT_SLOT) {
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        ItemStack input = container.getItemStack(INPUT_SLOT);
        if (input == null || ItemStack.isEmpty(input)) {
            if (machine.getProgress() != 0) {
                machine.setProgress(0);
                changed = true;
            }
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        OreCrusherRecipes.RecipeEntry recipe = OreCrusherRecipes.findByInput(input.getItemId());
        if (recipe == null) {
            if (machine.getProgress() != 0) {
                machine.setProgress(0);
                changed = true;
            }
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        int requiredInput = Math.max(1, recipe.inputQuantity);
        if (input.getQuantity() < requiredInput) {
            if (machine.getProgress() != 0) {
                machine.setProgress(0);
                changed = true;
            }
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        int tier = Math.max(0, machine.getTier());
        if (!canFitOutputs(container, recipe, tier, input.getItemId())) {
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        int consumptionPerSecond = Math.max(0, energy.getConsumption());
        int cost = 0;
        if (consumptionPerSecond > 0 && deltaSeconds > 0f) {
            cost = (int) Math.round(consumptionPerSecond * deltaSeconds);
            if (cost < 1) {
                cost = 1;
            }
        }
        if (cost > 0 && !consumeEnergy(context.getEnergyStorage(), cost)) {
            int available = energy.getEnergy();
            if (available < cost) {
                if (changed) {
                    context.markDirty();
                }
                return changed;
            }
            energy.setEnergy(available - cost);
        }

        int progressMax = Math.max(1, machine.getProgressMax());
        int progress = machine.getProgress() + 1;
        if (progress < progressMax) {
            machine.setProgress(progress);
            context.markDirty();
            return true;
        }

        machine.setProgress(0);
        boolean outputAdded = applyOutputs(container, recipe, tier, input.getItemId());
        if (outputAdded) {
            container.removeItemStackFromSlot(INPUT_SLOT, requiredInput);
            MachineItemAccess.markContainerDirty(context.getWorld(), context.getX(), context.getY(), context.getZ());
        }
        context.markDirty();
        return true;
    }

    /** Synchronizes machine and energy stats from the installed block prototype. */
    private void applyPrototypeStats(
            BlockType blockType,
            MachineComponent machine,
            EnergyNodeComponent energy) {
        if (blockType == null || machine == null || energy == null) {
            return;
        }

        String blockId = blockType.getId();
        int resolvedTier = -1;
        if (blockId != null && !blockId.isEmpty()) {
            MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
            if (asset != null) {
                resolvedTier = asset.resolveTierFromBlockId(blockId);
            }
        }
        if (resolvedTier < 0) {
            resolvedTier = getProtoTier(blockType, HyProTechComponents.MACHINE);
        }
        if (resolvedTier >= 0 && machine.getTier() != resolvedTier) {
            machine.setTier(resolvedTier);
        }

        Holder<ChunkStore> protoHolder = blockType.getBlockEntity();
        if (protoHolder == null) {
            return;
        }

        if (HyProTechComponents.MACHINE != null) {
            MachineComponent protoMachine = protoHolder.getComponent(HyProTechComponents.MACHINE);
            if (protoMachine != null && protoMachine.getProgressMax() > 0) {
                int desiredProgressMax = protoMachine.getProgressMax();
                if (machine.getProgressMax() != desiredProgressMax) {
                    machine.setProgressMax(desiredProgressMax);
                    if (machine.getProgress() > desiredProgressMax) {
                        machine.setProgress(0);
                    }
                }
            }
        }

        if (HyProTechComponents.ENERGY != null) {
            EnergyNodeComponent protoEnergy = protoHolder.getComponent(HyProTechComponents.ENERGY);
            if (protoEnergy != null) {
                if (protoEnergy.getCapacity() > 0 && energy.getCapacity() != protoEnergy.getCapacity()) {
                    energy.setCapacity(protoEnergy.getCapacity());
                    if (energy.getEnergy() > protoEnergy.getCapacity()) {
                        energy.setEnergy(protoEnergy.getCapacity());
                    }
                }
                if (protoEnergy.getConsumption() > 0 && energy.getConsumption() != protoEnergy.getConsumption()) {
                    energy.setConsumption(protoEnergy.getConsumption());
                }
                if (protoEnergy.getMaxTransfer() > 0 && energy.getMaxTransfer() != protoEnergy.getMaxTransfer()) {
                    energy.setMaxTransfer(protoEnergy.getMaxTransfer());
                }
            }
        }
    }

    /** Checks each possible output against the output slot range before processing. */
    private boolean canFitOutputs(
            ItemContainer container,
            OreCrusherRecipes.RecipeEntry recipe,
            int tier,
            String inputItemId) {
        List<MaterialQuantity> outputs = buildOutputList(recipe, tier, inputItemId, false);
        if (outputs.isEmpty()) {
            return false;
        }
        for (MaterialQuantity output : outputs) {
            if (output == null || output.getItemId() == null || output.getItemId().isEmpty()) {
                continue;
            }
            if (!canFitOutput(container, output.getItemId(), Math.max(1, output.getQuantity()))) {
                return false;
            }
        }
        return true;
    }

    /** Delegates a single output capacity check to the shared inventory helper. */
    private boolean canFitOutput(ItemContainer container, String itemId, int quantity) {
        return MachineCommonUtil.canFitOutput(
                container,
                itemId,
                quantity,
                OUTPUT_SLOT_START,
                OUTPUT_SLOT_COUNT);
    }

    /** Rolls bonus outputs and attempts to add each output to the inventory. */
    private boolean applyOutputs(
            ItemContainer container,
            OreCrusherRecipes.RecipeEntry recipe,
            int tier,
            String inputItemId) {
        boolean addedAny = false;
        List<MaterialQuantity> outputs = buildOutputList(recipe, tier, inputItemId, true);
        for (MaterialQuantity output : outputs) {
            if (output == null || output.getItemId() == null || output.getItemId().isEmpty()) {
                continue;
            }
            int qty = Math.max(1, output.getQuantity());
            boolean placed = false;
            for (int i = 0; i < OUTPUT_SLOT_COUNT; i++) {
                short slot = (short) (OUTPUT_SLOT_START + i);
                if (slot < 0 || slot >= container.getCapacity()) {
                    continue;
                }
                ItemStack existing = container.getItemStack(slot);
                if (existing != null && !ItemStack.isEmpty(existing)
                        && !existing.getItemId().equalsIgnoreCase(output.getItemId())) {
                    continue;
                }
                if (addToOutputSlots(container, output.getItemId(), qty)) {
                    placed = true;
                    addedAny = true;
                    break;
                }
            }
            if (!placed) {
                return false;
            }
        }
        return addedAny;
    }

    /** Adds an item to the configured output slot range. */
    private boolean addToOutputSlots(ItemContainer container, String itemId, int quantity) {
        return MachineCommonUtil.addToOutputSlots(
                container,
                itemId,
                quantity,
                OUTPUT_SLOT_START,
                OUTPUT_SLOT_COUNT);
    }

    /** Builds multiplied recipe outputs and adds eligible bonus drops, optionally rolling chances. */
    private List<MaterialQuantity> buildOutputList(
            OreCrusherRecipes.RecipeEntry recipe,
            int tier,
            String inputItemId,
            boolean rollBonuses) {
        List<MaterialQuantity> list = new ArrayList<>();
        int multiplier = Math.max(1, OreCrusherConfig.getOutputMultiplierForTier(tier));

        MaterialQuantity[] outputs = recipe.outputs;
        if (outputs == null || outputs.length == 0) {
            list.add(new MaterialQuantity(
                    recipe.outputItemId,
                    null,
                    null,
                    Math.max(1, recipe.outputQuantity) * multiplier,
                    null));
        } else {
            for (MaterialQuantity output : outputs) {
                if (output == null || output.getItemId() == null || output.getItemId().isEmpty()) {
                    continue;
                }
                int qty = Math.max(1, output.getQuantity()) * multiplier;
                list.add(new MaterialQuantity(output.getItemId(), null, null, qty, null));
            }
        }

        String recipeOutputId = recipe.outputItemId;
        List<OreCrusherConfig.BonusDrop> bonuses =
                OreCrusherConfig.getBonusDropsForOre(inputItemId, recipeOutputId);
        if (bonuses.isEmpty()) {
            return list;
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (OreCrusherConfig.BonusDrop bonus : bonuses) {
            if (bonus == null) {
                continue;
            }
            double chance = bonus.getChance(tier);
            if (chance <= 0.0) {
                continue;
            }
            if (rollBonuses && random.nextDouble() > chance) {
                continue;
            }
            String bonusItemId = bonus.getItemId();
            if ("__ore_powder__".equalsIgnoreCase(bonusItemId)) {
                bonusItemId = OreCrusherConfig.resolvePowderId(inputItemId, recipeOutputId);
            }
            if (bonusItemId == null || bonusItemId.isEmpty()) {
                continue;
            }
            list.add(new MaterialQuantity(bonusItemId, null, null, Math.max(1, bonus.getQuantity()), null));
        }

        return list;
    }

    /** Reads the block type strictly from a loaded chunk (API 0.7.5). */
    private static BlockType resolveLoadedBlockType(World world, int x, int y, int z) {
        if (world == null || y < ChunkUtil.MIN_Y || y >= ChunkUtil.HEIGHT) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return null;
        }
        return accessor.getBlockType(x, y, z);
    }

    private static BlockType resolveBlockTypeById(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return null;
        }
        int index = BlockType.getAssetMap().getIndex(blockId);
        if (index == Integer.MIN_VALUE) {
            return null;
        }
        return BlockType.getAssetMap().getAsset(index);
    }

    /** Delegates all-or-nothing energy extraction to the shared transactional helper. */
    private boolean consumeEnergy(EnergyStorage storage, int amount) {
        return MachineCommonUtil.consumeEnergy(storage, amount);
    }
}
