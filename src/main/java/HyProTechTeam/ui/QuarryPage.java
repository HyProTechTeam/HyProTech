package HyProTechTeam.ui;

import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.machine.AreaMachineComponent;
import HyProTechTeam.machine.MachineItemAccess;
import HyProTechTeam.machine.QuarryAreaManager;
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
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Method;
import java.util.Locale;

/** Controls the quarry's operating mode, mining area, storage and upgrades. */
public class QuarryPage extends GenericMachineUi<SideToggleEvent> {
    private static final String ACTION_TAKE_ITEMS = "TakeItems";
    private static final String ACTION_GIVE_TORCH = "GiveTorch";
    private static final String ACTION_WIDTH_MINUS = "WidthMinus";
    private static final String ACTION_WIDTH_PLUS = "WidthPlus";
    private static final String ACTION_DEPTH_MINUS = "DepthMinus";
    private static final String ACTION_DEPTH_PLUS = "DepthPlus";
    private static final String ACTION_TOGGLE_AREA = "ToggleArea";
    private static final String ACTION_TOGGLE_REPLACE = "ToggleReplace";

    private static final String PAGE_LAYOUT = "HyProTech_Quarry.ui";
    private static final long UPDATE_INTERVAL_MS = 250L;
    private static final int STORAGE_SLOT_COUNT = 10;
    private static final String[] STORAGE_SLOT_IDS = buildSlotIds("#StorageSlot");
    private static final String[] STORAGE_QTY_IDS = buildSlotIds("#StorageQty");
    private static final int DEFAULT_AREA = 5;
    private static final int MIN_AREA = 2;
    private static final int DEFAULT_MINING_TICKS = 40;
    private static final String GIVE_TORCH_LABEL = "Give Border Torch";
    private static final String ENABLE_LABEL = "TURN ON";
    private static final String DISABLE_LABEL = "TURN OFF";
    private static final String REPLACE_STATUS_ON = "Backfill: ON";
    private static final String REPLACE_STATUS_OFF = "Backfill: OFF";
    private static final String REPLACE_ENABLE_LABEL = "BACKFILL ON";
    private static final String REPLACE_DISABLE_LABEL = "BACKFILL OFF";

    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;
    private final ComponentType<ChunkStore, AreaMachineComponent> machineType;

    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastConsumption = Integer.MIN_VALUE;
    private String lastStorageKey = "";
    private String lastSlotsText = "";
    private int lastAreaWidth = Integer.MIN_VALUE;
    private int lastAreaDepth = Integer.MIN_VALUE;
    private Boolean lastAreaVisible;
    private Boolean lastEnabled;
    private Boolean lastReplaceToggleVisible;
    private String lastReplaceStatusText = "";
    private String lastReplaceButtonText = "";
    private long lastAreaToggleMs;
    private long lastUpdateMs;
    private long lastBorderParticleMs;

    public QuarryPage(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType,
            ComponentType<ChunkStore, AreaMachineComponent> machineType) {
        super(playerRef, blockRef, SideToggleEvent.CODEC);
        this.energyType = energyType;
        this.machineType = machineType;
    }

    @Override
    protected String getDefaultBaseBlockId() {
        return HyProTechIds.BLOCK_QUARRY;
    }

    @Override
    protected String getTierLabelSelector() {
        return "#QuarryTier";
    }

    @Override
    protected String getNextTierLabelSelector() {
        return "#QuarryNextTier";
    }

    @Override
    protected String getUpgradeStatsSelector() {
        return "#QuarryUpgradeStats";
    }

    /** Loads the layout, binds controls and displays the current quarry state. */
    @Override
    public void build(
            Ref<EntityStore> playerEntityRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append(PAGE_LAYOUT);
        initStaticUi(uiCommandBuilder);
        bindButtons(uiEventBuilder);

        World world = getWorld(store);
        ItemContainer inventory = getCombinedInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Handles quarry controls, upgrades, item collection and border-torch requests. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerEntityRef, Store<EntityStore> store, SideToggleEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }

        World world = getWorld(store);
        if (world == null) {
            return;
        }

        AreaMachineComponent machine = resolveQuarryMachine(world);
        if (machine == null) {
            machine = new AreaMachineComponent();
        }
        EnergyNodeComponent node = resolveQuarryEnergy(world);
        Vector3i pos = resolveBlockPosition(world);

        MachineUpgradeAsset asset = resolveUpgradeAsset(world);
        int tier = resolveCurrentTier(world, asset, machine.getTier());
        int maxArea = resolveMaxAreaForTier(asset, tier);
        int width = clampArea(normalizeArea(machine.getAreaWidth()), maxArea);
        int depth = clampArea(normalizeArea(machine.getAreaDepth()), maxArea);
        boolean visible = machine.isAreaVisible();
        int newWidth = width;
        int newDepth = depth;
        boolean newVisible = visible;
        QuarryAreaManager.TorchBounds torchBounds =
                pos == null ? null : resolveTorchBounds(world, pos, tier, maxArea);
        boolean hasTorchBounds = torchBounds != null;

        String action = data.getAction();
        // Torch-defined bounds take precedence over manual width and depth adjustments.
        if (hasTorchBounds) {
            if (ACTION_WIDTH_MINUS.equalsIgnoreCase(action)
                    || ACTION_WIDTH_PLUS.equalsIgnoreCase(action)
                    || ACTION_DEPTH_MINUS.equalsIgnoreCase(action)
                    || ACTION_DEPTH_PLUS.equalsIgnoreCase(action)) {
                sendPlayerMessage(playerEntityRef, store, "Area is defined by border torches.");
                return;
            }
        }
        if (ACTION_UPGRADE.equalsIgnoreCase(action)) {
            if (!executeUpgrade(playerEntityRef, store)) {
                sendUpdate(new UICommandBuilder());
                return;
            }
            update(node, machine, true);
            return;
        }
        if (ACTION_TAKE_ITEMS.equalsIgnoreCase(action)) {
            if (!handleTakeItems(store)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        }
        if (ACTION_GIVE_TORCH.equalsIgnoreCase(action)) {
            handleGiveTorch(playerEntityRef, store);
            return;
        }
        if (ACTION_WIDTH_MINUS.equalsIgnoreCase(action)) {
            newWidth = clampArea(width - 1, maxArea);
        } else if (ACTION_WIDTH_PLUS.equalsIgnoreCase(action)) {
            newWidth = clampArea(width + 1, maxArea);
        } else if (ACTION_DEPTH_MINUS.equalsIgnoreCase(action)) {
            newDepth = clampArea(depth - 1, maxArea);
        } else if (ACTION_DEPTH_PLUS.equalsIgnoreCase(action)) {
            newDepth = clampArea(depth + 1, maxArea);
        } else if (ACTION_TOGGLE_AREA.equalsIgnoreCase(action)) {
            long now = System.currentTimeMillis();
            if (lastAreaToggleMs != 0L && now - lastAreaToggleMs < 300L) {
                return;
            }
            lastAreaToggleMs = now;
            newVisible = !visible;
        } else if (ACTION_TOGGLE_ENABLED.equalsIgnoreCase(action)) {
            machine.setEnabled(!machine.isEnabled());
            machine.setProgress(0);
            storeQuarryMachine(world, machine);
            UICommandBuilder update = new UICommandBuilder();
            updateControls(update, machine);
            sendUpdate(update);
            return;
        } else if (ACTION_TOGGLE_REPLACE.equalsIgnoreCase(action)) {
            machine.setReplaceMinedBlocks(!machine.isReplaceMinedBlocks());
            storeQuarryMachine(world, machine);
            UICommandBuilder update = new UICommandBuilder();
            updateControls(update, machine);
            sendUpdate(update);
            return;
        } else {
            return;
        }

        // Persist area and visibility changes before updating the display and border visuals.
        boolean changed = false;
        if (newWidth != width || newDepth != depth) {
            machine.setAreaWidth(newWidth);
            machine.setAreaDepth(newDepth);
            storeQuarryMachine(world, machine);
            changed = true;
            if (visible && pos != null) {
                QuarryAreaManager.updateArea(world, pos, width, depth, newWidth, newDepth);
            }
        }

        if (newVisible != visible) {
            machine.setAreaVisible(newVisible);
            storeQuarryMachine(world, machine);
            changed = true;
            if (pos != null) {
                if (newVisible) {
                    QuarryAreaManager.showArea(world, pos, newWidth, newDepth);
                } else {
                    QuarryAreaManager.hideArea(world, pos, newWidth, newDepth);
                }
            }
        }

        if (changed) {
            UICommandBuilder update = new UICommandBuilder();
            updateArea(update, world, pos, machine);
            updateControls(update, machine);
            updateUpgradePanel(update, world, getCombinedInventory(store), false);
            sendUpdate(update);
        } else {
            sendUpdate(new UICommandBuilder());
        }
    }

    /** Refreshes the page when only an energy node is supplied. */
    public void update(EnergyNodeComponent node) {
        update(node, null, false);
    }

    /** Refreshes the page using both energy and machine state. */
    public void update(EnergyNodeComponent node, AreaMachineComponent machine) {
        update(node, machine, false);
    }

    private void update(EnergyNodeComponent node, AreaMachineComponent machine, boolean force) {
        if (node == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (!force && lastUpdateMs != 0L && now - lastUpdateMs < UPDATE_INTERVAL_MS) {
            return;
        }

        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        Store<EntityStore> store = playerEntityRef == null ? null : playerEntityRef.getStore();
        World world = getWorld(store);
        Vector3i pos = resolveBlockPosition(world);
        ItemContainer inventory = store == null ? null : getCombinedInventory(store);

        UICommandBuilder update = new UICommandBuilder();
        boolean changed = updateEnergy(update, node);
        changed |= updateArea(update, world, pos, machine);
        changed |= updateControls(update, machine);
        changed |= updateUpgradePanel(update, world, inventory, force);
        changed |= updateStorage(update);

        if (changed) {
            sendUpdate(update);
        } else if (force) {
            sendUpdate(new UICommandBuilder());
        }
        lastUpdateMs = now;
    }

    /** Provides initial labels before live quarry state is available. */
    private void initStaticUi(UICommandBuilder update) {
        update.set("#QuarryArea.Text", "Area: " + DEFAULT_AREA + " x " + DEFAULT_AREA);
        update.set("#GiveTorchButton.Text", GIVE_TORCH_LABEL);
        update.set("#QuarryStatus.Text", "Status: ON");
        update.set("#QuarryToggleButton.Text", DISABLE_LABEL);
        update.set("#QuarryReplaceStatus.Text", REPLACE_STATUS_OFF);
        update.set("#QuarryReplaceToggleButton.Text", REPLACE_ENABLE_LABEL);
        initUpgradePanelDefaults(update);
    }

    /** Resolves the quarry components and populates the initial display. */
    private boolean updateForWorld(UICommandBuilder update, World world, ItemContainer inventory) {
        if (world == null) {
            return false;
        }
        EnergyNodeComponent node = resolveQuarryEnergy(world);
        AreaMachineComponent machine = resolveQuarryMachine(world);
        Vector3i pos = resolveBlockPosition(world);
        if (node == null) {
            return false;
        }
        boolean changed = updateEnergy(update, node);
        changed |= updateArea(update, world, pos, machine);
        changed |= updateControls(update, machine);
        changed |= updateUpgradePanel(update, world, inventory, true);
        changed |= updateStorage(update);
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
        int progressMax = DEFAULT_MINING_TICKS;
        int maxArea = resolveMaxAreaForTier(asset, nextTier);

        if (targetPrototype != null) {
            if (energyType != null) {
                EnergyNodeComponent protoEnergy = targetPrototype.getComponent(energyType);
                if (protoEnergy != null) {
                    capacity = protoEnergy.getCapacity();
                    consumption = protoEnergy.getConsumption();
                }
            }
            if (machineType != null) {
                AreaMachineComponent protoMachine = targetPrototype.getComponent(machineType);
                if (protoMachine != null && protoMachine.getProgressMax() > 0) {
                    progressMax = protoMachine.getProgressMax();
                }
            }
        }

        double seconds = progressMax / 20.0;
        return "Capacity: " + EnergyUnits.formatJoules(capacity)
                + " | Base Consumption: " + EnergyUnits.formatJoulesPerSecond(consumption)
                + " | Speed: " + String.format(Locale.US, "%.2fs", seconds)
                + " | Max Area: " + maxArea + "x" + maxArea;
    }

    /** Updates the displayed energy and consumption when their values change. */
    private boolean updateEnergy(UICommandBuilder update, EnergyNodeComponent node) {
        boolean changed = false;

        int energy = node.getEnergy();
        int capacity = node.getCapacity();
        if (energy != lastEnergy || capacity != lastCapacity) {
            update.set("#QuarryEnergy.Text",
                    "Energy: " + EnergyUnits.formatEnergyWithCapacity(energy, capacity));
            lastEnergy = energy;
            lastCapacity = capacity;
            changed = true;
        }

        int consumption = node.getConsumption();
        if (consumption != lastConsumption) {
            update.set("#QuarryConsumption.Text",
                    "Consumption: " + EnergyUnits.formatJoulesPerSecond(consumption));
            lastConsumption = consumption;
            changed = true;
        }

        return changed;
    }

    /** Displays the quarry container's occupied slots, using a key to detect changes. */
    private boolean updateStorage(UICommandBuilder update) {
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null || !playerEntityRef.isValid()) {
            return false;
        }
        Store<EntityStore> store = playerEntityRef.getStore();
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

        ItemContainer container = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
        if (container == null) {
            return updateEmptyStorage(update);
        }

        short capacity = container.getCapacity();
        int used = 0;
        StringBuilder key = new StringBuilder();
        key.append("cap=").append(capacity).append('|');

        for (int i = 0; i < STORAGE_SLOT_COUNT; i++) {
            String itemId = "";
            String qtyText = "";
            if (i < capacity) {
                ItemStack stack = container.getItemStack((short) i);
                if (stack != null && !ItemStack.isEmpty(stack)) {
                    itemId = stack.getItemId();
                    int qty = stack.getQuantity();
                    qtyText = qty > 1 ? Integer.toString(qty) : "";
                    used++;
                }
            }
            key.append(itemId).append(':').append(qtyText).append('|');
        }

        String slotsText = "Slots: " + used + "/" + capacity;
        boolean changed = false;
        if (!slotsText.equals(lastSlotsText)) {
            update.set("#QuarryStorageSlots.Text", slotsText);
            lastSlotsText = slotsText;
            changed = true;
        }

        String newKey = key.toString();
        if (!newKey.equals(lastStorageKey)) {
            for (int i = 0; i < STORAGE_SLOT_COUNT; i++) {
                String itemId = "";
                String qtyText = "";
                if (i < capacity) {
                    ItemStack stack = container.getItemStack((short) i);
                    if (stack != null && !ItemStack.isEmpty(stack)) {
                        itemId = stack.getItemId();
                        int qty = stack.getQuantity();
                        qtyText = qty > 1 ? Integer.toString(qty) : "";
                    }
                }
                update.set(STORAGE_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(itemId));
                update.set(STORAGE_QTY_IDS[i] + ".Text", qtyText);
            }
            lastStorageKey = newKey;
            changed = true;
        }

        return changed;
    }

    /** Clears the storage preview when no container is available. */
    private boolean updateEmptyStorage(UICommandBuilder update) {
        boolean changed = false;
        String slotsText = "Slots: 0/0";
        if (!slotsText.equals(lastSlotsText)) {
            update.set("#QuarryStorageSlots.Text", slotsText);
            lastSlotsText = slotsText;
            changed = true;
        }
        if (!"empty".equals(lastStorageKey)) {
            for (int i = 0; i < STORAGE_SLOT_COUNT; i++) {
                update.set(STORAGE_SLOT_IDS[i] + ".ItemId", "");
                update.set(STORAGE_QTY_IDS[i] + ".Text", "");
            }
            lastStorageKey = "empty";
            changed = true;
        }
        return changed;
    }

    /** Displays manual or torch-defined bounds and periodically emits visible border particles. */
    private boolean updateArea(
            UICommandBuilder update,
            World world,
            Vector3i pos,
            AreaMachineComponent machine) {
        MachineUpgradeAsset asset = resolveUpgradeAsset(world);
        int componentTier = machine == null ? 0 : machine.getTier();
        int tier = resolveCurrentTier(world, asset, componentTier);
        int maxArea = resolveMaxAreaForTier(asset, tier);
        int width = clampArea(normalizeArea(machine == null ? 0 : machine.getAreaWidth()), maxArea);
        int depth = clampArea(normalizeArea(machine == null ? 0 : machine.getAreaDepth()), maxArea);
        QuarryAreaManager.TorchBounds torchBounds =
                world != null && pos != null ? resolveTorchBounds(world, pos, tier, maxArea) : null;
        String torchText = "";
        if (torchBounds != null) {
            width = torchBounds.getWidth();
            depth = torchBounds.getDepth();
            torchText = "Torch bounds: "
                    + torchBounds.getWidth() + " x " + torchBounds.getDepth()
                    + " (" + torchBounds.minX + "," + torchBounds.minZ
                    + " -> " + torchBounds.maxX + "," + torchBounds.maxZ + ")";
        } else if (world != null && pos != null) {
            torchText = "Torch bounds: NOT FOUND";
        }
        boolean visible = machine != null && machine.isAreaVisible();

        boolean changed = false;
        if (width != lastAreaWidth || depth != lastAreaDepth) {
            update.set("#QuarryArea.Text", "Area: " + width + " x " + depth);
            lastAreaWidth = width;
            lastAreaDepth = depth;
            changed = true;
        }
        update.set("#QuarryTorchDebug.Text", torchText);
        if (lastAreaVisible == null || visible != lastAreaVisible) {
            lastAreaVisible = visible;
            changed = true;
        }
        if (visible) {
            long now = System.currentTimeMillis();
            if (lastBorderParticleMs == 0L || now - lastBorderParticleMs > 1000L) {
                if (world != null && pos != null) {
                    QuarryAreaManager.spawnBorderParticles(world, pos, width, depth);
                }
                lastBorderParticleMs = now;
            }
        }
        return changed;
    }

    /** Reflects power and backfill state. */
    private boolean updateControls(UICommandBuilder update, AreaMachineComponent machine) {
        boolean changed = false;
        boolean enabled = machine == null || machine.isEnabled();
        if (lastEnabled == null || enabled != lastEnabled) {
            update.set("#QuarryStatus.Text", enabled ? "Status: ON" : "Status: OFF");
            update.set("#QuarryToggleButton.Text", enabled ? DISABLE_LABEL : ENABLE_LABEL);
            lastEnabled = enabled;
            changed = true;
        }

        boolean replaceMode = machine != null && machine.isReplaceMinedBlocks();
        String replaceStatus = replaceMode ? REPLACE_STATUS_ON : REPLACE_STATUS_OFF;
        if (!replaceStatus.equals(lastReplaceStatusText)) {
            update.set("#QuarryReplaceStatus.Text", replaceStatus);
            lastReplaceStatusText = replaceStatus;
            changed = true;
        }

        if (lastReplaceToggleVisible == null || !lastReplaceToggleVisible) {
            update.set("#QuarryReplaceToggleButton.Visible", true);
            lastReplaceToggleVisible = true;
            changed = true;
        }

        String replaceButtonText = replaceMode ? REPLACE_DISABLE_LABEL : REPLACE_ENABLE_LABEL;
        if (!replaceButtonText.equals(lastReplaceButtonText)) {
            update.set("#QuarryReplaceToggleButton.Text", replaceButtonText);
            lastReplaceButtonText = replaceButtonText;
            changed = true;
        }

        return changed;
    }

    private int resolveMaxAreaForTier(MachineUpgradeAsset asset, int tier) {
        int safeTier = Math.max(0, tier);
        if (asset != null) {
            String blockId = asset.resolveBlockIdForTier(safeTier);
            BlockType type = resolveBlockTypeById(blockId);
            if (type != null && type.getBlockEntity() != null && machineType != null) {
                AreaMachineComponent proto = type.getBlockEntity().getComponent(machineType);
                if (proto != null) {
                    int protoMax = Math.max(proto.getWidthMax(), proto.getDepthMax());
                    if (protoMax > 0) {
                        return protoMax;
                    }
                }
            }
        }
        return DEFAULT_AREA + (safeTier * 4);
    }

    private static QuarryAreaManager.TorchBounds resolveTorchBounds(
            World world,
            Vector3i pos,
            int tier,
            int maxArea) {
        try {
            Method fourArg = QuarryAreaManager.class.getMethod(
                    "getTorchBounds", World.class, Vector3i.class, int.class, int.class);
            Object res = fourArg.invoke(null, world, pos, tier, maxArea);
            return (QuarryAreaManager.TorchBounds) res;
        } catch (ReflectiveOperationException ignored) {
            return QuarryAreaManager.getTorchBounds(world, pos, tier);
        }
    }

    /** Moves quarry stacks into the player's hotbar or storage when a stack fits. */
    private boolean handleTakeItems(Store<EntityStore> store) {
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
        ItemContainer container = MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
        if (container == null) {
            return false;
        }
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return false;
        }
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        boolean movedAny = false;
        short capacity = container.getCapacity();
        // Prefer the hotbar, then storage; leave stacks in the quarry if neither can accept them.
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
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
            MoveTransaction<?> move = container.moveItemStackFromSlot(slot, quantity, target);
            if (move == null || !move.succeeded()) {
                move = container.moveItemStackFromSlot(slot, target);
            }
            if (move != null && move.succeeded()) {
                movedAny = true;
            }
        }
        if (movedAny) {
            MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
            return refreshStorage(store);
        }
        return false;
    }

    /** Gives two border torches if the player's hotbar or storage has room. */
    private void handleGiveTorch(Ref<EntityStore> playerEntityRef, Store<EntityStore> store) {
        if (store == null) {
            return;
        }
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return;
        }
        ItemStack torch = new ItemStack(HyProTechIds.BLOCK_BORDER_TORCH, 2);
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        if (hotbar != null && hotbar.canAddItemStack(torch)) {
            hotbar.addItemStack(torch);
            return;
        }
        if (storage != null && storage.canAddItemStack(torch)) {
            storage.addItemStack(torch);
            return;
        }
        sendPlayerMessage(playerEntityRef, store, "No space for Border Torch.");
    }

    private EnergyNodeComponent resolveQuarryEnergy(World world) {
        if (energyType != null) {
            EnergyNodeComponent node = resolveBlockComponent(world, energyType);
            if (node != null) {
                return node;
            }
        }
        return resolveEnergyNode(world);
    }

    private AreaMachineComponent resolveQuarryMachine(World world) {
        if (machineType != null) {
            AreaMachineComponent machine = resolveBlockComponent(world, machineType);
            if (machine != null) {
                return machine;
            }
        }
        return resolveAreaMachine(world);
    }

    private void storeQuarryMachine(World world, AreaMachineComponent machine) {
        if (machineType != null) {
            storeBlockComponent(world, machineType, machine);
            return;
        }
        storeAreaMachine(world, machine);
    }

    /** Builds indexed selectors for the fixed-size storage preview. */
    private static String[] buildSlotIds(String prefix) {
        String[] ids = new String[STORAGE_SLOT_COUNT];
        for (int i = 0; i < STORAGE_SLOT_COUNT; i++) {
            ids[i] = prefix + (i + 1);
        }
        return ids;
    }

    /** Refreshes storage immediately after an item transfer. */
    private boolean refreshStorage(Store<EntityStore> store) {
        UICommandBuilder update = new UICommandBuilder();
        if (updateStorage(update)) {
            sendUpdate(update);
            return true;
        }
        return false;
    }

    /** Binds the quarry controls to their corresponding action names. */
    private void bindButtons(UIEventBuilder uiEventBuilder) {
        bindUpgradeButton(uiEventBuilder);
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#GiveTorchButton",
                EventData.of("Action", ACTION_GIVE_TORCH));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#TakeItemsButton",
                EventData.of("Action", ACTION_TAKE_ITEMS));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#QuarryToggleButton",
                EventData.of("Action", ACTION_TOGGLE_ENABLED));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#QuarryReplaceToggleButton",
                EventData.of("Action", ACTION_TOGGLE_REPLACE));
    }

    /** Substitutes the configured default for an unset area dimension. */
    private static int normalizeArea(int value) {
        return value > 0 ? value : DEFAULT_AREA;
    }

    /** Restricts an area dimension to the configured minimum and tier maximum. */
    private static int clampArea(int value, int max) {
        if (value < MIN_AREA) {
            return MIN_AREA;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
