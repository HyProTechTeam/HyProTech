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

/** Implements the alloy smelter's prototype-driven tier settings, energy use, and processing cycle. */
public final class AlloySmelterMachine extends MasterMachine {
    public static final String ID = "HyProTech:alloy_smelter";
    private static final short INPUT_SLOT_START = 0;
    private static final int INPUT_SLOT_COUNT = AlloySmelterConfig.INPUT_SLOT_COUNT;
    private static final short OUTPUT_SLOT_START = (short) INPUT_SLOT_COUNT;
    private static final int OUTPUT_SLOT_COUNT = AlloySmelterConfig.OUTPUT_SLOT_COUNT;
    private static final int DEFAULT_PROCESSING_TICKS = 200;

    /** Returns the registry ID for this machine definition. */
    @Override
    public String id() {
        return ID;
    }

    /** Accepts the machine's base, tiered, and state block IDs via MachineUpgradeAsset or BlockIdUtil. */
    @Override
    public boolean matchesBlockId(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return false;
        }
        MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
        if (asset != null && HyProTechIds.BLOCK_ALLOY_SMELTER.equalsIgnoreCase(asset.getBaseBlockId())) {
            return true;
        }
        return isIdOrState(blockId, HyProTechIds.BLOCK_ALLOY_SMELTER);
    }

    /** Creates machine state at tier 0 using the base block prototype when available. */
    @Override
    public MachineComponent createMachineComponent() {
        BlockType baseType = resolveBlockTypeById(HyProTechIds.BLOCK_ALLOY_SMELTER);
        Holder<ChunkStore> protoHolder = baseType == null ? null : baseType.getBlockEntity();
        MachineComponent protoMachine = (protoHolder != null && HyProTechComponents.MACHINE != null)
                ? protoHolder.getComponent(HyProTechComponents.MACHINE)
                : null;

        MachineComponent component = protoMachine != null
                ? (MachineComponent) protoMachine.cloneSerializable()
                : new MachineComponent();

        if (component.getMachineId().isEmpty()) {
            component.setMachineId(ID);
        }
        component.setTier(0);
        if (component.getProgressMax() <= 0) {
            component.setProgressMax(DEFAULT_PROCESSING_TICKS);
        }
        return component;
    }

    /** Creates the initial machine energy node using the base block prototype when available. */
    @Override
    public EnergyNodeComponent createEnergyNode() {
        BlockType baseType = resolveBlockTypeById(HyProTechIds.BLOCK_ALLOY_SMELTER);
        Holder<ChunkStore> protoHolder = baseType == null ? null : baseType.getBlockEntity();
        EnergyNodeComponent protoEnergy = (protoHolder != null && HyProTechComponents.ENERGY != null)
                ? protoHolder.getComponent(HyProTechComponents.ENERGY)
                : null;

        EnergyNodeComponent node = protoEnergy != null
                ? (EnergyNodeComponent) protoEnergy.cloneSerializable()
                : new EnergyNodeComponent();

        node.setNodeType(EnergyNodeComponent.NodeType.MACHINE);
        node.setInputMask(EnergySide.ALL_MASK);
        node.setOutputMask(EnergySide.ALL_MASK);
        return node;
    }

    /** Reconciles the machine and energy node with defaults without reading legacy tier tables. */
    @Override
    public void configureDefaults(MachineComponent machine, EnergyNodeComponent energy) {
        super.configureDefaults(machine, energy);
        if (machine == null || energy == null) {
            return;
        }
        if (machine.getMachineId().isEmpty()) {
            machine.setMachineId(ID);
        }
        if (energy.getNodeType() != EnergyNodeComponent.NodeType.MACHINE) {
            energy.setNodeType(EnergyNodeComponent.NodeType.MACHINE);
        }
        if (energy.getInputMask() != EnergySide.ALL_MASK) {
            energy.setInputMask(EnergySide.ALL_MASK);
        }
        if (energy.getOutputMask() != EnergySide.ALL_MASK) {
            energy.setOutputMask(EnergySide.ALL_MASK);
        }
        if (machine.getProgressMax() <= 0) {
            machine.setProgressMax(DEFAULT_PROCESSING_TICKS);
        }
    }

    /** Synchronizes tier and prototype-defined stats from the loaded block in the world. */
    private boolean applyPrototypeSettings(
            BlockType originBlockType,
            MachineComponent machine,
            EnergyNodeComponent energy) {
        if (machine == null || energy == null) {
            return false;
        }
        boolean changed = false;

        int resolvedTier = resolveTierFromBlockType(originBlockType);
        if (resolvedTier >= 0 && machine.getTier() != resolvedTier) {
            machine.setTier(resolvedTier);
            changed = true;
        }

        Holder<ChunkStore> protoHolder = originBlockType == null ? null : originBlockType.getBlockEntity();
        if (protoHolder != null) {
            if (HyProTechComponents.ENERGY != null) {
                EnergyNodeComponent protoEnergy = protoHolder.getComponent(HyProTechComponents.ENERGY);
                if (protoEnergy != null) {
                    int protoCap = protoEnergy.getCapacity();
                    if (protoCap > 0 && energy.getCapacity() != protoCap) {
                        energy.setCapacity(protoCap);
                        if (energy.getEnergy() > protoCap) {
                            energy.setEnergy(protoCap);
                        }
                        changed = true;
                    }
                    int protoConsumption = protoEnergy.getConsumption();
                    if (protoConsumption > 0 && energy.getConsumption() != protoConsumption) {
                        energy.setConsumption(protoConsumption);
                        changed = true;
                    }
                    int protoTransfer = protoEnergy.getMaxTransfer();
                    if (protoTransfer > 0 && energy.getMaxTransfer() != protoTransfer) {
                        energy.setMaxTransfer(protoTransfer);
                        changed = true;
                    }
                }
            }
            if (HyProTechComponents.MACHINE != null) {
                MachineComponent protoMachine = protoHolder.getComponent(HyProTechComponents.MACHINE);
                if (protoMachine != null) {
                    int protoProgressMax = protoMachine.getProgressMax();
                    if (protoProgressMax > 0 && machine.getProgressMax() != protoProgressMax) {
                        machine.setProgressMax(protoProgressMax);
                        if (machine.getProgress() > protoProgressMax) {
                            machine.setProgress(0);
                        }
                        changed = true;
                    }
                }
            }
        }

/*         if (energy.getProgressMax() != machine.getProgressMax()) {
            energy.setProgressMax(machine.getProgressMax());
            changed = true;
        }
        if (energy.getProgress() != machine.getProgress()) {
            energy.setProgress(machine.getProgress());
            changed = true;
        } */
        return changed;
    }

    private int resolveTierFromBlockType(BlockType blockType) {
        if (blockType == null || blockType.getId() == null) {
            return -1;
        }
        String blockId = blockType.getId();
        MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
        if (asset != null) {
            int tier = asset.resolveTierFromBlockId(blockId);
            if (tier >= 0) {
                return tier;
            }
        }
        return getProtoTier(blockType, HyProTechComponents.MACHINE);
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

        configureDefaults(machine, energy);

        World world = context.getWorld();
        BlockType originBlockType = null;
        if (world != null) {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(context.getX(), context.getZ());
            BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
            if (accessor != null) {
                originBlockType = accessor.getBlockType(context.getX(), context.getY(), context.getZ());
            }
        }
        applyPrototypeSettings(originBlockType, machine, energy);

        boolean changed = beforeProgress != machine.getProgress()
                || beforeProgressMax != machine.getProgressMax()
                || beforeTier != machine.getTier()
                || beforeCapacity != energy.getCapacity()
                || beforeConsumption != energy.getConsumption()
                || beforeMaxTransfer != energy.getMaxTransfer();

        // A disabled machine resets progress and does no processing.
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

        // Without the required inventory and matching inputs, no recipe can advance.
        ItemContainer container = context.getItemContainer();
        if (container == null || container.getCapacity() < INPUT_SLOT_COUNT) {
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        // Find the first recipe for which the input slots contain enough items.
        AlloySmelterRecipes.RecipeEntry recipe = findMatchingRecipe(container);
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

        int tier = Math.max(0, machine.getTier());
        String primaryInputId = resolvePrimaryInputId(recipe);
        if (!canFitOutputs(container, recipe, tier, primaryInputId)) {
            if (changed) {
                context.markDirty();
            }
            return changed;
        }
        if (!hasInputs(container, recipe)) {
            if (machine.getProgress() != 0) {
                machine.setProgress(0);
                changed = true;
            }
            if (changed) {
                context.markDirty();
            }
            return changed;
        }

        // Convert per-second consumption to this tick's cost, rounding positive costs up to one.
        int consumptionPerSecond = Math.max(0, energy.getConsumption());
        int cost = 0;
        if (consumptionPerSecond > 0 && deltaSeconds > 0f) {
            cost = (int) Math.round(consumptionPerSecond * deltaSeconds);
            if (cost < 1) {
                cost = 1;
            }
        }

        // Try the transactional adapter first; fall back to the node's stored amount.
        if (cost > 0) {
            boolean consumed = consumeEnergy(context.getEnergyStorage(), cost);
            if (!consumed) {
                int available = energy.getEnergy();
                if (available < cost) {
                    if (changed) {
                        context.markDirty();
                    }
                    return changed;
                }
                energy.setEnergy(available - cost);
            }
        }

        // Advance by one processing step; produce output when the threshold is reached.
        int progressMax = Math.max(1, machine.getProgressMax());
        int progress = machine.getProgress() + 1;
        if (progress < progressMax) {
            machine.setProgress(progress);
            context.markDirty();
            return true;
        }

        // Consume input only when applying the outputs reports success.
        machine.setProgress(0);
        boolean outputAdded = applyOutputs(container, recipe, tier, primaryInputId);
        if (outputAdded) {
            consumeInputs(container, recipe);
            MachineItemAccess.markContainerDirty(world, context.getX(), context.getY(), context.getZ());
            changed = true;
        }
        context.markDirty();
        return changed;
    }

    /** Finds the first recipe whose required input quantities are present. */
    private AlloySmelterRecipes.RecipeEntry findMatchingRecipe(ItemContainer container) {
        if (container == null) {
            return null;
        }
        List<AlloySmelterRecipes.RecipeEntry> recipes = AlloySmelterRecipes.getRecipes();
        if (recipes == null || recipes.isEmpty()) {
            return null;
        }
        for (AlloySmelterRecipes.RecipeEntry recipe : recipes) {
            if (recipe == null) {
                continue;
            }
            if (hasInputs(container, recipe)) {
                return recipe;
            }
        }
        return null;
    }

    /** Checks all valid ingredient entries against the aggregate input-slot counts. */
    private boolean hasInputs(ItemContainer container, AlloySmelterRecipes.RecipeEntry recipe) {
        if (container == null || recipe == null) {
            return false;
        }
        MaterialQuantity[] inputs = recipe.inputs == null ? MaterialQuantity.EMPTY_ARRAY : recipe.inputs;
        boolean foundAny = false;
        for (MaterialQuantity input : inputs) {
            if (input == null || input.getItemId() == null || input.getItemId().isEmpty()) {
                continue;
            }
            foundAny = true;
            int required = Math.max(1, input.getQuantity());
            int available = countInputItem(container, input.getItemId());
            if (available < required) {
                return false;
            }
        }
        return foundAny;
    }

    /** Removes each recipe ingredient across matching input slots. */
    private void consumeInputs(ItemContainer container, AlloySmelterRecipes.RecipeEntry recipe) {
        if (container == null || recipe == null) {
            return;
        }
        MaterialQuantity[] inputs = recipe.inputs == null ? MaterialQuantity.EMPTY_ARRAY : recipe.inputs;
        for (MaterialQuantity input : inputs) {
            if (input == null || input.getItemId() == null || input.getItemId().isEmpty()) {
                continue;
            }
            int remaining = Math.max(1, input.getQuantity());
            for (short slot = 0; slot < INPUT_SLOT_COUNT && remaining > 0; slot++) {
                ItemStack stack = container.getItemStack(slot);
                if (stack == null || ItemStack.isEmpty(stack)) {
                    continue;
                }
                String stackId = stack.getItemId();
                if (stackId == null || !stackId.equalsIgnoreCase(input.getItemId())) {
                    continue;
                }
                int remove = Math.min(remaining, stack.getQuantity());
                container.removeItemStackFromSlot(slot, remove);
                remaining -= remove;
            }
        }
    }

    /** Sums matching item quantities across the input slots. */
    private int countInputItem(ItemContainer container, String itemId) {
        if (container == null || itemId == null || itemId.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (short slot = 0; slot < INPUT_SLOT_COUNT; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            String stackId = stack.getItemId();
            if (stackId != null && itemId.equalsIgnoreCase(stackId)) {
                total += stack.getQuantity();
            }
        }
        return total;
    }

    /** Returns the first valid recipe input ID, falling back to its legacy input ID. */
    private String resolvePrimaryInputId(AlloySmelterRecipes.RecipeEntry recipe) {
        if (recipe == null) {
            return null;
        }
        MaterialQuantity[] inputs = recipe.inputs == null ? MaterialQuantity.EMPTY_ARRAY : recipe.inputs;
        for (MaterialQuantity input : inputs) {
            if (input != null && input.getItemId() != null && !input.getItemId().isEmpty()) {
                return input.getItemId();
            }
        }
        return recipe.inputItemId;
    }

    /** Checks each possible output against the output slot range before processing. */
    private boolean canFitOutputs(
            ItemContainer container,
            AlloySmelterRecipes.RecipeEntry recipe,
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
            AlloySmelterRecipes.RecipeEntry recipe,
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
                if (existing != null && !ItemStack.isEmpty(existing)) {
                    String existingId = existing.getItemId();
                    if (existingId != null && !existingId.equalsIgnoreCase(output.getItemId())) {
                        continue;
                    }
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
            AlloySmelterRecipes.RecipeEntry recipe,
            int tier,
            String inputItemId,
            boolean rollBonuses) {
        List<MaterialQuantity> list = new ArrayList<>();
        // Temporary stub: keep reading output multiplier and bonus drops from AlloySmelterConfig until migrated.
        int multiplier = Math.max(1, AlloySmelterConfig.getOutputMultiplierForTier(tier));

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

        List<AlloySmelterConfig.BonusDrop> bonuses =
                AlloySmelterConfig.getBonusDropsForInput(inputItemId);
        if (bonuses == null || bonuses.isEmpty()) {
            return list;
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (AlloySmelterConfig.BonusDrop bonus : bonuses) {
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
            if (bonusItemId == null || bonusItemId.isEmpty()) {
                continue;
            }
            list.add(new MaterialQuantity(bonusItemId, null, null, Math.max(1, bonus.getQuantity()), null));
        }

        return list;
    }

    /** Delegates all-or-nothing energy extraction to the shared transactional helper. */
    private boolean consumeEnergy(EnergyStorage storage, int amount) {
        return MachineCommonUtil.consumeEnergy(storage, amount);
    }

    /** Matches a base block ID or one of its state variants. */
    private static boolean isIdOrState(String blockId, String baseId) {
        return BlockIdUtil.isIdOrState(blockId, baseId);
    }
}
