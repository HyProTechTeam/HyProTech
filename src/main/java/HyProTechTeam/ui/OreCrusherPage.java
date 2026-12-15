package HyProTechTeam.ui;

import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.machine.MachineComponent;
import HyProTechTeam.machine.MachineItemAccess;
import HyProTechTeam.machine.OreCrusherConfig;
import HyProTechTeam.machine.OreCrusherRecipes;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.MaterialQuantity;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackSlotTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.ui.ItemGridSlot;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Displays crusher status, recipes, inventory interactions and tier upgrades. */
public class OreCrusherPage extends BaseDnDPage {
    private static final String ACTION_TAKE_INPUT = "TakeInput";
    private static final String ACTION_TAKE_OUTPUT = "TakeOutput";
    private static final String ACTION_RECIPE_SELECT = "RecipeSelect";
    private static final String ACTION_RECIPE_LOAD = "RecipeLoad";
    private static final String ACTION_RECIPE_QTY_MINUS = "RecipeQtyMinus";
    private static final String ACTION_RECIPE_QTY_PLUS = "RecipeQtyPlus";
    private static final String ACTION_RECIPE_QTY_PLUS_TEN = "RecipeQtyPlusTen";
    private static final String ACTION_RECIPE_QTY_ALL = "RecipeQtyAll";

    private static final String PAGE_LAYOUT = "HyProTech_OreCrusher_HyUI_v2.ui";
    private static final long UPDATE_INTERVAL_MS = 250L;
    private static final int DEFAULT_PROCESSING_TICKS = 200;

    private static final String ENABLE_LABEL = "TURN ON";
    private static final String DISABLE_LABEL = "TURN OFF";
    private static final short INPUT_SLOT = 0;
    private static final int INPUT_SLOT_COUNT = 1;
    private static final short OUTPUT_SLOT_START = 1;
    private static final int OUTPUT_SLOT_COUNT = OreCrusherConfig.OUTPUT_SLOT_COUNT;

    private static final String[] BONUS_ROW_IDS = {
            "#BonusRow1",
            "#BonusRow2",
            "#BonusRow3",
            "#BonusRow4",
            "#BonusRow5"
    };
    private static final String[] BONUS_SLOT_IDS = {
            "#BonusSlot1",
            "#BonusSlot2",
            "#BonusSlot3",
            "#BonusSlot4",
            "#BonusSlot5"
    };
    private static final String[] BONUS_NAME_IDS = {
            "#BonusName1",
            "#BonusName2",
            "#BonusName3",
            "#BonusName4",
            "#BonusName5"
    };
    private static final String[] BONUS_CHANCE_IDS = {
            "#BonusChance1",
            "#BonusChance2",
            "#BonusChance3",
            "#BonusChance4",
            "#BonusChance5"
    };

    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;
    private final ComponentType<ChunkStore, MachineComponent> machineType;

    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastConsumption = Integer.MIN_VALUE;
    private int lastYield = Integer.MIN_VALUE;
    private int lastProgress = Integer.MIN_VALUE;
    private int lastProgressMax = Integer.MIN_VALUE;
    private String lastBonusKey = "";
    private String lastRecipeGridKey = "";
    private String lastRecipeDetailsKey = "";
    private Boolean lastEnabled;
    private long lastUpdateMs;
    private int selectedRecipeIndex = -1;
    private int recipeQuantity = 1;

    public OreCrusherPage(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType,
            ComponentType<ChunkStore, MachineComponent> machineType) {
        super(playerRef, blockRef);
        this.energyType = energyType;
        this.machineType = machineType;
    }

    @Override
    protected String getDefaultBaseBlockId() {
        return HyProTechIds.BLOCK_ORE_CRUSHER;
    }

    @Override
    protected int getInputSlotCount() {
        return INPUT_SLOT_COUNT;
    }

    @Override
    protected int getOutputSlotCount() {
        return OUTPUT_SLOT_COUNT;
    }

    @Override
    protected String getTierLabelSelector() {
        return "#CrusherTier";
    }

    @Override
    protected String getNextTierLabelSelector() {
        return "#CrusherNextTier";
    }

    @Override
    protected String getUpgradeStatsSelector() {
        return "#CrusherUpgradeStats";
    }

    @Override
    protected void onMachineContainerChanged(Store<EntityStore> store) {
        if (store == null) {
            return;
        }
        World world = getWorld(store);
        if (world == null) {
            return;
        }
        MachineComponent machine = resolveMachine(world);
        ItemContainer recipeInventory = getCombinedInventory(store);
        ItemContainer container = resolveMachineContainer(store);

        UICommandBuilder update = new UICommandBuilder();
        boolean changed = updateRecipeDetails(update, recipeInventory);
        changed |= updateBonusPanel(update, world, machine, container);
        if (changed) {
            sendUpdate(update);
        }
    }

    /** Loads the layout, binds controls and grids, and populates the initial state. */
    @Override
    public void build(
            Ref<EntityStore> playerEntityRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append(PAGE_LAYOUT);
        initStaticUi(uiCommandBuilder);
        bindButtons(uiEventBuilder);
        bindItemGrids(uiEventBuilder);

        World world = getWorld(store);
        ItemContainer inventory = getCombinedInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Routes inventory gestures, recipe actions, machine controls and upgrades. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerEntityRef, Store<EntityStore> store, MachineUiEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }

        if (handleGridAction(store, data)) {
            return;
        }

        String action = data.getAction();
        if (ACTION_RECIPE_SELECT.equalsIgnoreCase(action)) {
            handleRecipeSelect(store, data);
            return;
        }

        World world = getWorld(store);
        if (world == null) {
            return;
        }

        MachineComponent machine = resolveMachine(world);
        if (machine == null) {
            //machine = new MachineComponent();
            return;
        }
        EnergyNodeComponent node = resolveEnergyNode(world);

        if (ACTION_UPGRADE.equalsIgnoreCase(action)) {
            if (!executeUpgrade(playerEntityRef, store)) {
                sendUpdate(new UICommandBuilder());
                return;
            }
            if (node != null && machine != null) {
                update(node, machine, true);
            } else {
                sendUpdate(new UICommandBuilder());
            }
            return;
        }
        if (ACTION_TOGGLE_ENABLED.equalsIgnoreCase(action)) {
            machine.setEnabled(!machine.isEnabled());
            machine.setProgress(0);
            storeMachine(world, machine);
            UICommandBuilder update = new UICommandBuilder();
            updateControls(update, machine);
            updateProgress(update, machine);
            sendUpdate(update);
            return;
        }
        if (ACTION_TAKE_INPUT.equalsIgnoreCase(action)) {
            if (!handleTakeInput(store)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        }
        if (ACTION_TAKE_OUTPUT.equalsIgnoreCase(action)) {
            if (!handleTakeOutput(store)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        }
        if (ACTION_RECIPE_LOAD.equalsIgnoreCase(action)) {
            if (!handleLoadRecipe(store)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        }
        if (ACTION_RECIPE_QTY_MINUS.equalsIgnoreCase(action)
                || ACTION_RECIPE_QTY_PLUS.equalsIgnoreCase(action)
                || ACTION_RECIPE_QTY_PLUS_TEN.equalsIgnoreCase(action)
                || ACTION_RECIPE_QTY_ALL.equalsIgnoreCase(action)) {
            handleRecipeQuantity(action, store);
            return;
        }
    }

    /** Requests a throttled refresh from the current energy and machine components. */
    public void update(EnergyNodeComponent node, MachineComponent machine) {
        update(node, machine, false);
    }

    /** Updates changed status, recipes, slots, bonus drops and upgrade information. */
    public void update(EnergyNodeComponent node, MachineComponent machine, boolean force) {
        if (node == null || machine == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (!force && lastUpdateMs != 0L && now - lastUpdateMs < UPDATE_INTERVAL_MS) {
            return;
        }

        Ref<EntityStore> playerEntityRef = playerRef == null ? null : playerRef.getReference();
        Store<EntityStore> store = (playerEntityRef == null || !playerEntityRef.isValid())
                ? null
                : playerEntityRef.getStore();
        World world = getWorld(store);
        ItemContainer inventory = store == null ? null : getCombinedInventory(store);

        UICommandBuilder update = new UICommandBuilder();
        boolean changed = updateEnergy(update, node);
        changed |= updateProgress(update, machine);
        changed |= updateYield(update, world, machine);
        changed |= updateControls(update, machine);
        changed |= updateUpgradePanel(update, world, inventory, force);
        changed |= updateSlots(update);
        changed |= updateRecipeGrid(update);
        changed |= updateRecipeDetails(update, inventory);
        changed |= updateBonusPanel(update, world, machine, resolveMachineContainer(store));

        if (changed) {
            sendUpdate(update);
        } else if (force) {
            sendUpdate(new UICommandBuilder());
        }
        lastUpdateMs = now;
    }

    /** Initializes labels and empty grids before live machine state is available. */
    private void initStaticUi(UICommandBuilder update) {
        update.set("#CrusherEnergy.Text", "Energy: 0 / 0");
        update.set("#CrusherConsumption.Text", "Consumption: 0 J/s");
        update.set("#CrusherProgress.Text", "Progress: 0%");
        update.set("#CrusherYield.Text", "Yield: 2x");
        update.set("#CrusherStatus.Text", "Status: ON");
        update.set("#CrusherToggleButton.Text", DISABLE_LABEL);
        update.set("#HiddenMachineGrids.Visible", true);
        initUpgradePanelDefaults(update);
        update.set("#InputGrid.Slots", buildEmptySlots(INPUT_SLOT_COUNT, true));
        update.set("#OutputGrid.Slots", buildEmptySlots(OUTPUT_SLOT_COUNT, true));
        updateRecipeGrid(update);
        updateRecipeDetails(update, null);
        updateBonusPanel(update, null, null, null);
    }

    /** Resolves machine state and populates the page on build. */
    private boolean updateForWorld(
            UICommandBuilder update,
            World world,
            ItemContainer inventory) {
        if (world == null) {
            return false;
        }
        EnergyNodeComponent node = resolveEnergyNode(world);
        MachineComponent machine = resolveMachine(world);
        if (node == null || machine == null) {
            return false;
        }
        boolean changed = updateEnergy(update, node);
        changed |= updateProgress(update, machine);
        changed |= updateYield(update, world, machine);
        changed |= updateControls(update, machine);
        changed |= updateUpgradePanel(update, world, inventory, true);
        changed |= updateSlots(update);
        changed |= updateRecipeGrid(update);
        changed |= updateRecipeDetails(update, inventory);

        ItemContainer container = null;
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            if (BlockAccessor.loaded(world, chunkIndex) != null) {
                container = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
            }
        }
        changed |= updateBonusPanel(update, world, machine, container);
        return changed;
    }

    @Override
    protected String buildNextTierStatsText(
            BlockType targetType,
            Holder<ChunkStore> targetPrototype,
            MachineUpgradeAsset asset,
            int nextTier) {
        int capacity = 0;
        int consumption = 0;
        int progressMax = DEFAULT_PROCESSING_TICKS;
        int yield = resolveOutputMultiplierForTier(nextTier);

        if (targetPrototype != null) {
            if (energyType != null) {
                EnergyNodeComponent protoEnergy = targetPrototype.getComponent(energyType);
                if (protoEnergy != null) {
                    capacity = protoEnergy.getCapacity();
                    consumption = protoEnergy.getConsumption();
                }
            }
            if (machineType != null) {
                MachineComponent protoMachine = targetPrototype.getComponent(machineType);
                if (protoMachine != null && protoMachine.getProgressMax() > 0) {
                    progressMax = protoMachine.getProgressMax();
                }
            }
        }

        double seconds = progressMax / 20.0;
        return "Capacity: " + EnergyUnits.formatJoules(capacity)
                + " | Consumption: " + EnergyUnits.formatJoulesPerSecond(consumption)
                + " | Speed: " + String.format(Locale.US, "%.2fs", seconds)
                + " | Yield: " + yield + "x";
    }

    private int resolveOutputMultiplierForTier(int tier) {
        return OreCrusherConfig.getOutputMultiplierForTier(Math.max(0, tier));
    }

    /** Updates displayed stored energy and consumption when they change. */
    private boolean updateEnergy(UICommandBuilder update, EnergyNodeComponent node) {
        boolean changed = false;
        int energy = node.getEnergy();
        int capacity = node.getCapacity();
        if (energy != lastEnergy || capacity != lastCapacity) {
            update.set("#CrusherEnergy.Text",
                    "Energy: " + EnergyUnits.formatEnergyWithCapacity(energy, capacity));
            lastEnergy = energy;
            lastCapacity = capacity;
            changed = true;
        }

        int consumption = node.getConsumption();
        if (consumption != lastConsumption) {
            update.set("#CrusherConsumption.Text",
                    "Consumption: " + EnergyUnits.formatJoulesPerSecond(consumption));
            lastConsumption = consumption;
            changed = true;
        }

        return changed;
    }

    /** Updates the displayed crusher processing progress from MachineComponent. */
    private boolean updateProgress(UICommandBuilder update, MachineComponent machine) {
        int progressMax = Math.max(1, machine.getProgressMax());
        int progress = Math.max(0, machine.getProgress());
        if (progress != lastProgress || progressMax != lastProgressMax) {
            int percent = (int) Math.round(100.0 * progress / progressMax);
            update.set("#CrusherProgress.Text", "Progress: " + percent + "%");
            lastProgress = progress;
            lastProgressMax = progressMax;
            return true;
        }
        return false;
    }

    /** Updates the tier-dependent output multiplier shown on the page. */
    private boolean updateYield(UICommandBuilder update, World world, MachineComponent machine) {
        MachineUpgradeAsset asset = resolveUpgradeAsset(world);
        int fallbackTier = machine == null ? 0 : machine.getTier();
        int tier = resolveCurrentTier(world, asset, fallbackTier);
        int yield = resolveOutputMultiplierForTier(tier);
        if (yield != lastYield) {
            update.set("#CrusherYield.Text", "Yield: " + yield + "x");
            lastYield = yield;
            return true;
        }
        return false;
    }

    /** Displays the machine's enabled state and toggle label. */
    private boolean updateControls(UICommandBuilder update, MachineComponent machine) {
        boolean enabled = machine == null || machine.isEnabled();
        if (lastEnabled == null || enabled != lastEnabled) {
            update.set("#CrusherStatus.Text", enabled ? "Status: ON" : "Status: OFF");
            update.set("#CrusherToggleButton.Text", enabled ? DISABLE_LABEL : ENABLE_LABEL);
            lastEnabled = enabled;
            return true;
        }
        return false;
    }

    /** Displays bonus drops and tier-dependent chances for the ore currently in the input. */
    private boolean updateBonusPanel(
            UICommandBuilder update,
            World world,
            MachineComponent machine,
            ItemContainer container) {
        MachineUpgradeAsset asset = resolveUpgradeAsset(world);
        int fallbackTier = machine == null ? 0 : machine.getTier();
        int tier = resolveCurrentTier(world, asset, fallbackTier);
        ItemStack input = (container == null || container.getCapacity() <= INPUT_SLOT)
                ? null
                : container.getItemStack(INPUT_SLOT);
        String oreId = (input == null || ItemStack.isEmpty(input)) ? null : input.getItemId();
        OreCrusherRecipes.RecipeEntry recipe = oreId == null ? null : OreCrusherRecipes.findByInput(oreId);
        String recipeOutputId = recipe == null ? null : recipe.outputItemId;
        List<OreCrusherConfig.BonusDrop> drops = OreCrusherConfig.getBonusDropsForOre(oreId, recipeOutputId);

        StringBuilder keyBuilder = new StringBuilder();
        keyBuilder.append(tier).append('|');
        for (OreCrusherConfig.BonusDrop drop : drops) {
            if (drop == null) {
                continue;
            }
            keyBuilder.append(drop.getItemId())
                    .append(':')
                    .append(drop.getQuantity())
                    .append(':')
                    .append(Math.round(drop.getChance(tier) * 100))
                    .append('|');
        }
        String bonusKey = keyBuilder.toString();
        if (bonusKey.equals(lastBonusKey)) {
            return false;
        }
        lastBonusKey = bonusKey;

        update.set("#BonusHeader.Text", "Bonus Drops");
        boolean hasDrops = !drops.isEmpty();
        update.set("#BonusEmpty.Visible", !hasDrops);
        update.set("#BonusEmpty.Text", hasDrops ? "" : "Insert ore to see bonus drops.");

        int count = Math.min(drops.size(), BONUS_ROW_IDS.length);
        for (int i = 0; i < BONUS_ROW_IDS.length; i++) {
            boolean visible = i < count;
            update.set(BONUS_ROW_IDS[i] + ".Visible", visible);
            if (!visible) {
                continue;
            }
            OreCrusherConfig.BonusDrop drop = drops.get(i);
            if (drop == null) {
                update.set(BONUS_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(null));
                update.set(BONUS_NAME_IDS[i] + ".Text", "");
                update.set(BONUS_CHANCE_IDS[i] + ".Text", "");
                continue;
            }
            String bonusItemId = drop.getItemId();
            if ("__ore_powder__".equalsIgnoreCase(bonusItemId)) {
                bonusItemId = OreCrusherConfig.resolvePowderId(oreId, recipeOutputId);
            }
            if ("__random_crystal__".equalsIgnoreCase(bonusItemId)) {
                bonusItemId = "Ingredient_Crystal_Blue";
            }
            update.set(BONUS_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(bonusItemId));
            update.set(BONUS_NAME_IDS[i] + ".Text", formatBonusName(bonusItemId));
            int percent = (int) Math.round(drop.getChance(tier) * 100);
            update.set(BONUS_CHANCE_IDS[i] + ".Text", percent + "%");
        }

        return true;
    }

    /** Rebuilds recipe icons when the available crusher recipe inputs change. */
    private boolean updateRecipeGrid(UICommandBuilder update) {
        List<OreCrusherRecipes.RecipeEntry> recipes = OreCrusherRecipes.getRecipes();
        StringBuilder keyBuilder = new StringBuilder();
        for (OreCrusherRecipes.RecipeEntry entry : recipes) {
            if (entry == null) {
                continue;
            }
            keyBuilder.append(entry.inputItemId).append('|');
        }
        String key = keyBuilder.toString();
        if (key.equals(lastRecipeGridKey)) {
            return false;
        }
        lastRecipeGridKey = key;

        List<ItemGridSlot> slots = new ArrayList<>(recipes.size());
        for (OreCrusherRecipes.RecipeEntry entry : recipes) {
            if (entry == null) {
                continue;
            }
            ItemStack stack = new ItemStack(entry.inputItemId, Math.max(1, entry.inputQuantity));
            slots.add(createSlot(stack, true));
        }
        update.set("#RecipeGrid.Slots", slots);
        return true;
    }

    /** Displays the selected recipe, requested quantity and available ingredients. */
    private boolean updateRecipeDetails(UICommandBuilder update, ItemContainer inventory) {
        OreCrusherRecipes.RecipeEntry entry = getSelectedRecipeEntry();
        if (entry == null) {
            String key = "empty";
            if (key.equals(lastRecipeDetailsKey)) {
                return false;
            }
            lastRecipeDetailsKey = key;
            update.set("#RecipeDetailsEmpty.Visible", true);
            update.set("#RecipeDetails.Visible", false);
            update.set("#RecipeEmptyText.Text", "Select a recipe to see requirements.");
            clearRecipeDetails(update);
            return true;
        }

        int quantity = Math.max(1, recipeQuantity);
        int outputQty = Math.max(1, entry.outputQuantity) * quantity;
        int available = inventory == null ? 0 : countItemIgnoreCase(inventory, entry.inputItemId);
        int needed = Math.max(1, entry.inputQuantity) * quantity;
        String detailKey = entry.inputItemId + "|" + quantity + "|" + outputQty + "|" + available;
        if (detailKey.equals(lastRecipeDetailsKey)) {
            return false;
        }
        lastRecipeDetailsKey = detailKey;

        update.set("#RecipeDetailsEmpty.Visible", false);
        update.set("#RecipeDetails.Visible", true);
        update.set("#RecipeOutputSlot.ItemId", UiItemIds.safeItemId(entry.outputItemId));
        update.set("#RecipeOutputName.Text", formatItemName(entry.outputItemId));
        update.set("#RecipeOutputQty.Text", "x" + outputQty);

        MaterialQuantity[] inputs = entry.inputs == null ? MaterialQuantity.EMPTY_ARRAY : entry.inputs;
        int row = 0;
        for (MaterialQuantity input : inputs) {
            if (input == null || input.getItemId() == null || input.getItemId().isEmpty()) {
                continue;
            }
            if (row >= 4) {
                break;
            }
            int qty = Math.max(1, input.getQuantity()) * quantity;
            update.set("#RecipeReqRow" + (row + 1) + ".Visible", true);
            update.set("#RecipeReqSlot" + (row + 1) + ".ItemId", UiItemIds.safeItemId(input.getItemId()));
            update.set("#RecipeReqText" + (row + 1) + ".Text",
                    formatItemName(input.getItemId()) + " x" + qty);
            row++;
        }
        for (int i = row; i < 4; i++) {
            update.set("#RecipeReqRow" + (i + 1) + ".Visible", false);
            update.set("#RecipeReqSlot" + (i + 1) + ".ItemId", "");
            update.set("#RecipeReqText" + (i + 1) + ".Text", "");
        }

        update.set("#RecipeQtyLabel.Text", "x" + quantity);
        update.set("#RecipeCostText.Text", "Need " + needed + " | Have " + available);
        return true;
    }

    /** Clears recipe icons and labels when no recipe is selected. */
    private void clearRecipeDetails(UICommandBuilder update) {
        update.set("#RecipeOutputSlot.ItemId", "");
        update.set("#RecipeOutputName.Text", "");
        update.set("#RecipeOutputQty.Text", "");
        for (int i = 1; i <= 4; i++) {
            update.set("#RecipeReqRow" + i + ".Visible", false);
            update.set("#RecipeReqSlot" + i + ".ItemId", "");
            update.set("#RecipeReqText" + i + ".Text", "");
        }
        update.set("#RecipeQtyLabel.Text", "x1");
        update.set("#RecipeCostText.Text", "");
    }

    /** Selects a valid recipe grid entry and resets the requested quantity. */
    private void handleRecipeSelect(Store<EntityStore> store, MachineUiEvent data) {
        List<OreCrusherRecipes.RecipeEntry> recipes = OreCrusherRecipes.getRecipes();
        if (recipes.isEmpty()) {
            return;
        }
        Integer slotIndex = data == null ? null : data.getSlotIndex();
        if (slotIndex == null && data != null) {
            slotIndex = data.getSourceSlotId();
        }
        if (slotIndex == null) {
            return;
        }
        int index = slotIndex;
        if (index < 0 || index >= recipes.size()) {
            return;
        }
        selectedRecipeIndex = index;
        recipeQuantity = 1;

        UICommandBuilder update = new UICommandBuilder();
        ItemContainer inventory = store == null ? null : getCombinedInventory(store);
        updateRecipeDetails(update, inventory);
        sendUpdate(update);
    }

    /** Adjusts requested recipe quantity within the inventory-based limit. */
    private void handleRecipeQuantity(String action, Store<EntityStore> store) {
        OreCrusherRecipes.RecipeEntry entry = getSelectedRecipeEntry();
        if (entry == null) {
            return;
        }
        int max = resolveMaxRecipeQuantity(entry, store);
        int quantity = Math.max(1, recipeQuantity);
        if (ACTION_RECIPE_QTY_MINUS.equalsIgnoreCase(action)) {
            quantity = Math.max(1, quantity - 1);
        } else if (ACTION_RECIPE_QTY_PLUS.equalsIgnoreCase(action)) {
            quantity = Math.min(max, quantity + 1);
        } else if (ACTION_RECIPE_QTY_PLUS_TEN.equalsIgnoreCase(action)) {
            quantity = Math.min(max, quantity + 10);
        } else if (ACTION_RECIPE_QTY_ALL.equalsIgnoreCase(action)) {
            quantity = max;
        }
        if (quantity != recipeQuantity) {
            recipeQuantity = quantity;
            UICommandBuilder update = new UICommandBuilder();
            ItemContainer inventory = store == null ? null : getCombinedInventory(store);
            updateRecipeDetails(update, inventory);
            sendUpdate(update);
        }
    }

    /** Moves the selected recipe's ore from player inventory into the crusher input. */
    private boolean handleLoadRecipe(Store<EntityStore> store) {
        if (store == null) {
            return false;
        }
        OreCrusherRecipes.RecipeEntry entry = getSelectedRecipeEntry();
        if (entry == null) {
            return false;
        }
        World world = getWorld(store);
        if (world == null) {
            return false;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return false;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return false;
        }
        ItemContainer machineContainer = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
        if (machineContainer == null || machineContainer.getCapacity() <= INPUT_SLOT) {
            return false;
        }

        ItemContainer combined = getCombinedInventory(store);
        if (combined == null) {
            return false;
        }

        int quantity = Math.max(1, recipeQuantity);
        int required = Math.max(1, entry.inputQuantity) * quantity;
        if (countItemIgnoreCase(combined, entry.inputItemId) < required) {
            sendPlayerMessage(playerRef.getReference(), store, "Missing ore.");
            return false;
        }
        String actualItemId = resolveMatchingInventoryItemId(combined, entry.inputItemId);
        if (actualItemId == null) {
            sendPlayerMessage(playerRef.getReference(), store, "Missing ore.");
            return false;
        }

        ItemStack requiredStack = new ItemStack(actualItemId, required);
        ItemStack existing = machineContainer.getItemStack(INPUT_SLOT);
        boolean slotEmpty = existing == null || ItemStack.isEmpty(existing);
        if (!slotEmpty && !existing.getItemId().equalsIgnoreCase(actualItemId)) {
            sendPlayerMessage(playerRef.getReference(), store, "Input slot is occupied.");
            return false;
        }

        boolean canAdd = machineContainer.canAddItemStackToSlot(INPUT_SLOT, requiredStack, true, true);
        boolean forceInsert = false;
        if (!canAdd) {
            if (!slotEmpty) {
                sendPlayerMessage(playerRef.getReference(), store, "Input slot is full.");
                return false;
            }
            forceInsert = true;
        }

        if (!combined.canRemoveItemStack(requiredStack)) {
            sendPlayerMessage(playerRef.getReference(), store, "Missing ore.");
            return false;
        }
        ItemStackTransaction remove = combined.removeItemStack(requiredStack);
        if (remove == null || !remove.succeeded()) {
            sendPlayerMessage(playerRef.getReference(), store, "Failed to take ore.");
            return false;
        }

        ItemStackSlotTransaction add = forceInsert
                ? machineContainer.setItemStackForSlot(INPUT_SLOT, requiredStack, true)
                : machineContainer.addItemStackToSlot(INPUT_SLOT, requiredStack);
        if (add == null || !add.succeeded()) {
            ItemStackTransaction refund = combined.addItemStack(requiredStack);
            if (refund == null || !refund.succeeded()) {
                sendPlayerMessage(playerRef.getReference(), store, "Failed to load ore (refund failed).");
            } else {
                sendPlayerMessage(
                        playerRef.getReference(),
                        store,
                        forceInsert ? "Invalid ore for this machine." : "Failed to load ore.");
            }
            return false;
        }

        MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
        refreshSlots(store);

        UICommandBuilder update = new UICommandBuilder();
        ItemContainer inventory = getCombinedInventory(store);
        updateRecipeDetails(update, inventory);
        sendUpdate(update);
        return true;
    }

    /** Computes a selectable recipe count from available ore, with a minimum of one. */
    private int resolveMaxRecipeQuantity(OreCrusherRecipes.RecipeEntry entry, Store<EntityStore> store) {
        if (entry == null || store == null) {
            return 1;
        }
        ItemContainer inventory = getCombinedInventory(store);
        if (inventory == null) {
            return 1;
        }
        int available = countItemIgnoreCase(inventory, entry.inputItemId);
        int perRecipe = Math.max(1, entry.inputQuantity);
        int max = available / perRecipe;
        return Math.max(1, max);
    }

    /** Returns the selected recipe only while its index remains valid. */
    private OreCrusherRecipes.RecipeEntry getSelectedRecipeEntry() {
        List<OreCrusherRecipes.RecipeEntry> recipes = OreCrusherRecipes.getRecipes();
        if (selectedRecipeIndex < 0 || selectedRecipeIndex >= recipes.size()) {
            return null;
        }
        return recipes.get(selectedRecipeIndex);
    }

    /** Turns a namespaced item ID into a readable recipe label. */
    private static String formatItemName(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return "";
        }
        String raw = itemId;
        int colonIndex = raw.indexOf(':');
        if (colonIndex >= 0) {
            raw = raw.substring(colonIndex + 1);
        }
        boolean isOre = raw.startsWith("Ore_");
        raw = raw.replaceFirst("^HyProTech_", "");
        raw = raw.replaceFirst("^Ingredient_", "");
        if (isOre && raw.length() > 4) {
            raw = raw.substring(4);
        }
        raw = raw.replace('_', ' ');
        String title = toTitleCase(raw);
        if (isOre) {
            return title + " Ore";
        }
        return title;
    }

    /** Formats words in a generated item label using the root locale. */
    private static String toTitleCase(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String[] parts = input.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            String word = part;
            if (part.length() > 1) {
                word = part.substring(0, 1).toUpperCase(Locale.ROOT)
                        + part.substring(1).toLowerCase(Locale.ROOT);
            } else {
                word = part.toUpperCase(Locale.ROOT);
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(word);
        }
        return out.toString();
    }

    /** Moves the input stack into the player's hotbar or storage when it fits. */
    private boolean handleTakeInput(Store<EntityStore> store) {
        if (store == null) {
            return false;
        }
        World world = getWorld(store);
        if (world == null) {
            return false;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return false;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return false;
        }
        ItemContainer machineContainer = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
        if (machineContainer == null || machineContainer.getCapacity() <= INPUT_SLOT) {
            return false;
        }
        ItemStack input = machineContainer.getItemStack(INPUT_SLOT);
        if (input == null || ItemStack.isEmpty(input)) {
            return false;
        }
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return false;
        }
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        ItemContainer target = null;
        if (hotbar != null && hotbar.canAddItemStack(input)) {
            target = hotbar;
        } else if (storage != null && storage.canAddItemStack(input)) {
            target = storage;
        }
        if (target == null) {
            return false;
        }
        int quantity = input.getQuantity();
        MoveTransaction<?> move = machineContainer.moveItemStackFromSlot(INPUT_SLOT, quantity, target);
        if (move == null || !move.succeeded()) {
            move = machineContainer.moveItemStackFromSlot(INPUT_SLOT, target);
        }
        if (move != null && move.succeeded()) {
            MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
            return refreshSlots(store);
        }
        return false;
    }

    /** Moves output stacks into the player's hotbar or storage when they fit. */
    private boolean handleTakeOutput(Store<EntityStore> store) {
        if (store == null) {
            return false;
        }
        World world = getWorld(store);
        if (world == null) {
            return false;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return false;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return false;
        }
        ItemContainer machineContainer = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
        if (machineContainer == null || machineContainer.getCapacity() <= OUTPUT_SLOT_START) {
            return false;
        }
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return false;
        }
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        boolean movedAny = false;
        for (int i = 0; i < OUTPUT_SLOT_COUNT; i++) {
            short slot = (short) (OUTPUT_SLOT_START + i);
            if (slot >= machineContainer.getCapacity()) {
                continue;
            }
            ItemStack stack = machineContainer.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            ItemContainer target = null;
            if (hotbar != null && hotbar.canAddItemStack(stack)) {
                target = hotbar;
            } else if (storage != null && storage.canAddItemStack(stack)) {
                target = storage;
            }
            if (target == null) {
                continue;
            }
            int quantity = stack.getQuantity();
            MoveTransaction<?> move = machineContainer.moveItemStackFromSlot(slot, quantity, target);
            if (move == null || !move.succeeded()) {
                move = machineContainer.moveItemStackFromSlot(slot, target);
            }
            if (move != null && move.succeeded()) {
                movedAny = true;
            }
        }
        if (movedAny) {
            MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
            return refreshSlots(store);
        }
        return false;
    }

    /** Formats bonus-drop item IDs and recognizes the random-crystal placeholder. */
    private String formatBonusName(String itemId) {
        if (itemId == null) {
            return "";
        }
        if ("__random_crystal__".equalsIgnoreCase(itemId)) {
            return "Random Crystal";
        }
        String name = itemId;
        String hyProTechPrefix = "HyProTech_";
        if (name.startsWith(hyProTechPrefix)) {
            name = name.substring(hyProTechPrefix.length());
        }
        String ingredientPrefix = "Ingredient_";
        if (name.startsWith(ingredientPrefix)) {
            name = name.substring(ingredientPrefix.length());
        }
        return name.replace('_', ' ');
    }

    /** Binds recipe selection and machine-grid click and drag events. */
    private void bindItemGrids(UIEventBuilder uiEventBuilder) {
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotClicking,
                "#RecipeGrid",
                EventData.of("Action", ACTION_RECIPE_SELECT));
        bindGridEvents(uiEventBuilder);
    }

    /** Binds the crusher's machine, recipe and upgrade buttons to action events. */
    private void bindButtons(UIEventBuilder uiEventBuilder) {
        bindUpgradeButton(uiEventBuilder);
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#CrusherToggleButton",
                EventData.of("Action", ACTION_TOGGLE_ENABLED));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#TakeInputButton",
                EventData.of("Action", ACTION_TAKE_INPUT));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#TakeOutputButton",
                EventData.of("Action", ACTION_TAKE_OUTPUT));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#RecipeConfirmButton",
                EventData.of("Action", ACTION_RECIPE_LOAD));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#RecipeQtyMinus",
                EventData.of("Action", ACTION_RECIPE_QTY_MINUS));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#RecipeQtyPlus",
                EventData.of("Action", ACTION_RECIPE_QTY_PLUS));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#RecipeQtyPlusTen",
                EventData.of("Action", ACTION_RECIPE_QTY_PLUS_TEN));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#RecipeQtyAll",
                EventData.of("Action", ACTION_RECIPE_QTY_ALL));
    }
}
