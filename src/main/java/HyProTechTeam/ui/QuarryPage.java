package HyProTechTeam.ui;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.HyProTechComponents;
import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.UpgradePersistence;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.machine.AreaMachineComponent;
import HyProTechTeam.machine.MachineComponent;
import HyProTechTeam.machine.MachineItemAccess;
import HyProTechTeam.machine.QuarryAreaManager;
import HyProTechTeam.machine.QuarryConfig;

import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.ListTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockComponentChunk;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Controls the quarry's operating mode, mining area, storage and upgrades. */
public class QuarryPage extends InteractiveCustomUIPage<SideToggleEvent> {
    private static final String ACTION_UPGRADE = "Upgrade";
    private static final String ACTION_TAKE_ITEMS = "TakeItems";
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
    private static final String[] UPGRADE_ROW_IDS = {
            "#UpgradeReqRow1",
            "#UpgradeReqRow2",
            "#UpgradeReqRow3",
            "#UpgradeReqRow4"
    };
    private static final String[] UPGRADE_SLOT_IDS = {
            "#UpgradeReqSlot1",
            "#UpgradeReqSlot2",
            "#UpgradeReqSlot3",
            "#UpgradeReqSlot4"
    };
    private static final String[] UPGRADE_NAME_IDS = {
            "#UpgradeReqName1",
            "#UpgradeReqName2",
            "#UpgradeReqName3",
            "#UpgradeReqName4"
    };
    private static final String[] UPGRADE_QTY_IDS = {
            "#UpgradeReqQty1",
            "#UpgradeReqQty2",
            "#UpgradeReqQty3",
            "#UpgradeReqQty4"
    };

    private Ref<ChunkStore> blockRef;
    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;
    private final ComponentType<ChunkStore, AreaMachineComponent> machineType;
    private Vector3i blockPosition;
    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastConsumption = Integer.MIN_VALUE;
    private int lastTier = Integer.MIN_VALUE;
    private String lastReqKey = "";
    private String lastButtonText = "";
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
        super(playerRef, CustomPageLifetime.CanDismiss, SideToggleEvent.CODEC);
        this.blockRef = blockRef;
        this.energyType = energyType;
        this.machineType = machineType;
    }

    /** Returns the currently tracked quarry component reference. */
    public Ref<ChunkStore> getBlockRef() {
        return blockRef;
    }

    /** Loads the layout, binds controls and displays the current quarry state. */
    @Override
    public void build(
            Ref<EntityStore> playerRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append(PAGE_LAYOUT);
        initStaticUi(uiCommandBuilder);
        bindButtons(uiEventBuilder);

        World world = getWorld(store);
        ItemContainer inventory = getPlayerInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Handles quarry controls, upgrades, item collection and border-torch requests. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerRef, Store<EntityStore> store, SideToggleEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }

        World world = getWorld(store);
        if (world == null) {
            return;
        }

        AreaMachineComponent machine = resolveMachine(world);
        if (machine == null) {
            machine = new AreaMachineComponent();
        }
        EnergyNodeComponent node = resolveNode(world);
        Vector3i pos = resolveBlockPosition(world);

        MachineUpgradeAsset asset = resolveUpgradeAsset(world, pos);
        int tier = resolveCurrentTier(world, pos, machine, asset);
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
            if ("WidthMinus".equalsIgnoreCase(action)
                    || "WidthPlus".equalsIgnoreCase(action)
                    || "DepthMinus".equalsIgnoreCase(action)
                    || "DepthPlus".equalsIgnoreCase(action)) {
                sendPlayerMessage(playerRef, store, "Area is defined by border torches.");
                return;
            }
        }
        if (ACTION_UPGRADE.equalsIgnoreCase(action)) {
            if (!handleUpgrade(playerRef, store, world, pos, machine, node)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        } else if (ACTION_TAKE_ITEMS.equalsIgnoreCase(action)) {
            if (!handleTakeItems(store)) {
                sendUpdate(new UICommandBuilder());
            }
            return;
        } else if ("GiveTorch".equalsIgnoreCase(action)) {
            handleGiveTorch(store);
            return;
        } else if ("WidthMinus".equalsIgnoreCase(action)) {
            newWidth = clampArea(width - 1, maxArea);
        } else if ("WidthPlus".equalsIgnoreCase(action)) {
            newWidth = clampArea(width + 1, maxArea);
        } else if ("DepthMinus".equalsIgnoreCase(action)) {
            newDepth = clampArea(depth - 1, maxArea);
        } else if ("DepthPlus".equalsIgnoreCase(action)) {
            newDepth = clampArea(depth + 1, maxArea);
        } else if ("ToggleArea".equalsIgnoreCase(action)) {
            long now = System.currentTimeMillis();
            if (lastAreaToggleMs != 0L && now - lastAreaToggleMs < 300L) {
                return;
            }
            lastAreaToggleMs = now;
            newVisible = !visible;
        } else if ("ToggleEnabled".equalsIgnoreCase(action)) {
            machine.setEnabled(!machine.isEnabled());
            machine.setProgress(0);
            storeMachine(world, machine);
            UICommandBuilder update = new UICommandBuilder();
            updateControls(update, machine);
            sendUpdate(update);
            return;
        } else if ("ToggleReplace".equalsIgnoreCase(action)) {
            machine.setReplaceMinedBlocks(!machine.isReplaceMinedBlocks());
            storeMachine(world, machine);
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
            storeMachine(world, machine);
            changed = true;
            if (visible && pos != null) {
                QuarryAreaManager.updateArea(world, pos, width, depth, newWidth, newDepth);
            }
        }

        if (newVisible != visible) {
            machine.setAreaVisible(newVisible);
            storeMachine(world, machine);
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
            String reqKey = updateUpgradePanel(update, world, pos, machine, getPlayerInventory(store));
            if (!reqKey.equals(lastReqKey)) {
                lastReqKey = reqKey;
            }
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
        ItemContainer inventory = store == null ? null : getPlayerInventory(store);

        UICommandBuilder update = new UICommandBuilder();
        boolean changed = updateEnergy(update, node);
        changed |= updateArea(update, world, pos, machine);
        changed |= updateControls(update, machine);
        String reqKey = updateUpgradePanel(update, world, pos, machine, inventory);
        if (!reqKey.equals(lastReqKey)) {
            lastReqKey = reqKey;
            changed = true;
        }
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
        update.set("#QuarryTier.Text", "Tier: " + formatTierLabel(0));
        update.set("#QuarryArea.Text", "Area: " + DEFAULT_AREA + " x " + DEFAULT_AREA);
        update.set("#GiveTorchButton.Text", GIVE_TORCH_LABEL);
        update.set("#QuarryStatus.Text", "Status: ON");
        update.set("#QuarryToggleButton.Text", DISABLE_LABEL);
        update.set("#QuarryReplaceStatus.Text", REPLACE_STATUS_OFF);
        update.set("#QuarryReplaceToggleButton.Text", REPLACE_ENABLE_LABEL);
        updateUpgradePanel(update, null, null, null, null);
    }

    /** Resolves the quarry components and populates the initial display. */
    private boolean updateForWorld(UICommandBuilder update, World world, ItemContainer inventory) {
        if (world == null) {
            return false;
        }
        EnergyNodeComponent node = resolveNode(world);
        AreaMachineComponent machine = resolveMachine(world);
        Vector3i pos = resolveBlockPosition(world);
        if (node == null) {
            return false;
        }
        boolean changed = updateEnergy(update, node);
        changed |= updateArea(update, world, pos, machine);
        changed |= updateControls(update, machine);
        String reqKey = updateUpgradePanel(update, world, pos, machine, inventory);
        if (!reqKey.equals(lastReqKey)) {
            lastReqKey = reqKey;
            changed = true;
        }
        changed |= updateStorage(update);
        return changed;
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
        if (playerEntityRef == null) {
            return false;
        }
        Store<EntityStore> store = playerEntityRef.getStore();
        World world = getWorld(store);
        Vector3i pos = resolveBlockPosition(world);
        if (world == null || pos == null) {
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
        MachineUpgradeAsset asset = resolveUpgradeAsset(world, pos);
        int tier = resolveCurrentTier(world, pos, machine, asset);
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

    /** Reflects power and backfill state, including a configuration-locked backfill mode. */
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

    /** Shows next-tier statistics and compares upgrade requirements with player inventory. */
    private String updateUpgradePanel(
            UICommandBuilder update,
            World world,
            Vector3i pos,
            AreaMachineComponent machine,
            ItemContainer inventory) {
        MachineUpgradeAsset asset = resolveUpgradeAsset(world, pos);
        int tier = resolveCurrentTier(world, pos, machine, asset);
        if (tier != lastTier) {
            update.set("#QuarryTier.Text", "Tier: " + formatTierLabel(tier));
            lastTier = tier;
        }

        int nextTier = tier + 1;
        boolean hasNextTier = asset != null && asset.canUpgradeTo(nextTier);
        String nextBlockId = hasNextTier ? asset.resolveBlockIdForTier(nextTier) : null;
        int nextIndex = nextBlockId == null ? Integer.MIN_VALUE : BlockType.getAssetMap().getIndex(nextBlockId);
        BlockType nextBlockType = nextIndex == Integer.MIN_VALUE
                ? null
                : BlockType.getAssetMap().getAsset(nextIndex);
        if (nextBlockType == null || nextBlockType == BlockType.EMPTY) {
            hasNextTier = false;
        }

        String nextText = hasNextTier
                ? "Next: " + formatTierLabel(nextTier)
                : "Next: Max";
        update.set("#QuarryNextTier.Text", nextText);

        String statsText = hasNextTier
                ? buildNextTierStatsFromPrototype(nextBlockType, asset, nextTier)
                : "Max tier reached.";
        update.set("#QuarryUpgradeStats.Text", statsText);

        List<MachineUpgradeAsset.ItemAmount> requirements = List.of();
        if (hasNextTier) {
            MachineUpgradeAsset.TierData tierData = asset.getUpgradeTierData(nextTier);
            if (tierData != null && tierData.getRequirements() != null) {
                requirements = tierData.getRequirements();
            }
        }

        int visibleCount = Math.min(requirements.size(), UPGRADE_ROW_IDS.length);
        int[] owned = new int[visibleCount];
        boolean canUpgrade = hasNextTier && inventory != null;
        StringBuilder reqKey = new StringBuilder();
        for (int i = 0; i < visibleCount; i++) {
            MachineUpgradeAsset.ItemAmount requirement = requirements.get(i);
            String itemId = requirement == null ? "" : requirement.getItemId();
            int requiredQty = requirement == null ? 0 : Math.max(0, requirement.getQuantity());
            owned[i] = inventory == null ? 0 : countItem(inventory, itemId);
            if (owned[i] < requiredQty) {
                canUpgrade = false;
            }
            reqKey.append(itemId)
                    .append('=')
                    .append(owned[i])
                    .append('/')
                    .append(requiredQty)
                    .append(';');
        }

        String buttonText = hasNextTier
                ? (canUpgrade ? "Upgrade" : "Missing Items")
                : "Max Tier";
        update.set("#UpgradeButton.Text", buttonText);
        if (!buttonText.equals(lastButtonText)) {
            lastButtonText = buttonText;
        }

        update.set("#UpgradeReqEmpty.Text", "No further upgrades.");
        update.set("#UpgradeReqEmpty.Visible", !hasNextTier);
        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            boolean visible = hasNextTier && i < visibleCount;
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", visible);
            if (visible) {
                MachineUpgradeAsset.ItemAmount requirement = requirements.get(i);
                String itemId = requirement == null ? "" : requirement.getItemId();
                int requiredQty = requirement == null ? 0 : Math.max(0, requirement.getQuantity());
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(itemId));
                update.set(UPGRADE_NAME_IDS[i] + ".Text", UiItemIds.resolveItemDisplayName(itemId));
                update.set(UPGRADE_QTY_IDS[i] + ".Text", owned[i] + "/" + requiredQty);
            } else {
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
                update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
                update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
            }
        }

        reqKey.append("tier=").append(tier).append("|button=").append(buttonText);
        return reqKey.toString();
    }

    private String buildNextTierStatsFromPrototype(
            BlockType targetType,
            MachineUpgradeAsset asset,
            int nextTier) {
        int capacity = 0;
        int consumption = 0;
        int progressMax = DEFAULT_MINING_TICKS;
        int maxArea = resolveMaxAreaForTier(asset, nextTier);

        if (targetType != null && targetType.getBlockEntity() != null) {
            Holder<ChunkStore> proto = targetType.getBlockEntity();
            if (energyType != null) {
                EnergyNodeComponent protoEnergy = proto.getComponent(energyType);
                if (protoEnergy != null) {
                    capacity = protoEnergy.getCapacity();
                    consumption = protoEnergy.getConsumption();
                }
            }
            if (machineType != null) {
                AreaMachineComponent protoMachine = proto.getComponent(machineType);
                if (protoMachine != null) {
                    if (protoMachine.getProgressMax() > 0) {
                        progressMax = protoMachine.getProgressMax();
                    }
                }
            }
        }

        double seconds = progressMax / 20.0;
        return "Capacity: " + EnergyUnits.formatJoules(capacity)
                + " | Base Consumption: " + EnergyUnits.formatJoulesPerSecond(consumption)
                + " | Speed: " + String.format(Locale.US, "%.2fs", seconds)
                + " | Max Area: " + maxArea + "x" + maxArea;
    }

    /** Consumes required materials, applies the new tier and preserves the container on swap. */
    private boolean handleUpgrade(
            Ref<EntityStore> playerRef,
            Store<EntityStore> store,
            World world,
            Vector3i pos,
            AreaMachineComponent machine,
            EnergyNodeComponent node) {
        if (world == null || pos == null || machine == null || node == null) {
            return false;
        }

        MachineUpgradeAsset.TransitionPlan plan = MachineUpgradeAsset.planUpgrade(world, pos, 1);
        if (plan == null) {
            sendPlayerMessage(playerRef, store, "Quarry cannot be upgraded further.");
            return false;
        }

        ItemContainer inventory = getPlayerInventory(store);
        if (inventory == null) {
            return false;
        }

        List<MachineUpgradeAsset.ItemAmount> requirements = plan.getItems();
        List<ItemStack> stacks = new ArrayList<>(requirements.size());
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null
                    || requirement.getItemId() == null
                    || requirement.getItemId().isEmpty()
                    || requirement.getQuantity() <= 0) {
                continue;
            }
            String actualItemId = resolveMatchingInventoryItemId(inventory, requirement.getItemId());
            if (actualItemId == null) {
                sendPlayerMessage(playerRef, store, "Missing upgrade materials.");
                return false;
            }
            stacks.add(new ItemStack(actualItemId, requirement.getQuantity()));
        }

        if (!stacks.isEmpty() && !inventory.canRemoveItemStacks(stacks)) {
            sendPlayerMessage(playerRef, store, "Missing upgrade materials.");
            return false;
        }

        if (!stacks.isEmpty()) {
            ListTransaction<ItemStackTransaction> transaction = inventory.removeItemStacks(stacks);
            if (transaction == null || !transaction.succeeded()) {
                sendPlayerMessage(playerRef, store, "Upgrade failed.");
                return false;
            }
        }

        if (!UpgradePersistence.executeTierTransition(world, pos, plan)) {
            if (!stacks.isEmpty()) {
                inventory.addItemStacks(stacks);
            }
            sendPlayerMessage(playerRef, store, "Upgrade failed.");
            return false;
        }

        sendPlayerMessage(
                playerRef,
                store,
                "Upgraded quarry to " + formatTierLabel(plan.getTargetTier()) + ".");
        update(node, machine, true);
        return true;
    }

    private MachineUpgradeAsset resolveUpgradeAsset(World world, Vector3i pos) {
        String blockId = resolveLoadedBlockId(world, pos);
        if (blockId != null) {
            MachineUpgradeAsset byBlock = MachineUpgradeAsset.findForBlockId(blockId);
            if (byBlock != null) {
                return byBlock;
            }
        }
        return MachineUpgradeAsset.findByBaseBlockId(HyProTechIds.BLOCK_QUARRY);
    }

    private int resolveCurrentTier(
            World world,
            Vector3i pos,
            AreaMachineComponent machine,
            MachineUpgradeAsset asset) {
        String blockId = resolveLoadedBlockId(world, pos);
        if (blockId != null) {
            MachineUpgradeAsset targetAsset = asset != null ? asset : MachineUpgradeAsset.findForBlockId(blockId);
            if (targetAsset != null) {
                int resolved = targetAsset.resolveTierFromBlockId(blockId);
                if (resolved >= 0) {
                    return resolved;
                }
            }
        }
        return machine == null ? 0 : Math.max(0, machine.getTier());
    }

    private int resolveMaxAreaForTier(MachineUpgradeAsset asset, int tier) {
        int safeTier = Math.max(0, tier);
        if (asset != null) {
            String blockId = asset.resolveBlockIdForTier(safeTier);
            if (blockId != null) {
                int index = BlockType.getAssetMap().getIndex(blockId);
                if (index != Integer.MIN_VALUE) {
                    BlockType type = BlockType.getAssetMap().getAsset(index);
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

    // Hytale Server API 0.7.5: чтение BlockType через загруженный чанк без BlockAccessor.blockTypeAt
    private static String resolveLoadedBlockId(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return null;
        }
        BlockType blockType = accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
        return blockType == null ? null : blockType.getId();
    }

    private static String formatTierLabel(int tier) {
        return tier <= 0 ? "Basic" : "Tier " + tier;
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
    private void handleGiveTorch(Store<EntityStore> store) {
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
        sendPlayerMessage(playerRef.getReference(), store, "No space for Border Torch.");
    }

    /** Returns the player's storage container for upgrade-material checks. */
    private ItemContainer getPlayerInventory(Store<EntityStore> store) {
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return null;
        }
        ItemContainer combined = inventory.getCombinedHotbarFirst();
        return combined != null ? combined : inventory.getStorage();
    }

    /** Returns the full player inventory for hotbar and storage transfers. */
    private Inventory getPlayerInventoryFull(Store<EntityStore> store) {
        if (store == null) {
            return null;
        }
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null) {
            return null;
        }
        Player player = store.getComponent(playerEntityRef, Player.getComponentType());
        if (player == null) {
            return null;
        }
        return player.getInventory();
    }

    /** Totals matching item quantities across the supplied container. */
    private int countItem(ItemContainer container, String itemId) {
        if (container == null || itemId == null || itemId.isEmpty()) {
            return 0;
        }
        short capacity = container.getCapacity();
        int total = 0;
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            if (itemId.equalsIgnoreCase(stack.getItemId())) {
                total += stack.getQuantity();
            }
        }
        return total;
    }

    /** Formats common ingredient IDs as readable requirement labels. */
    private String resolveMatchingInventoryItemId(ItemContainer container, String itemId) {
        if (container == null || itemId == null || itemId.isEmpty()) {
            return null;
        }
        short capacity = container.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            String slotId = stack.getItemId();
            if (slotId != null && itemId.equalsIgnoreCase(slotId)) {
                return slotId;
            }
        }
        return null;
    }

    /** Refreshes the tracked reference if the block was replaced during an upgrade. */
    Ref<ChunkStore> resolveBlockRef(World world) {
        if (world == null) {
            return blockRef;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return blockRef;
        }
        Ref<ChunkStore> ref =
                BlockComponentCompat.blockReference(world, pos.getX(), pos.getY(), pos.getZ());
        if (ref != null && (blockRef == null || ref.getIndex() != blockRef.getIndex())) {
            blockRef = ref;
        }
        return blockRef;
    }

    /** Looks up the energy node by position, then by the current reference. */
    private EnergyNodeComponent resolveNode(World world) {
        if (world == null) {
            return null;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            EnergyNodeComponent node =
                    BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), energyType);
            if (node != null) {
                return node;
            }
        }
        Ref<ChunkStore> resolvedRef = resolveBlockRef(world);
        Store<ChunkStore> chunkStore = world.getChunkStore().getStore();
        try {
            return chunkStore.getComponent(resolvedRef, energyType);
        } catch (IllegalStateException ignored) {
            return null;
        }
    }

    /** Looks up the machine state by position, then by the current reference. */
    private AreaMachineComponent resolveMachine(World world) {
        if (world == null) {
            return null;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            AreaMachineComponent node =
                    BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), machineType);
            if (node != null) {
                return node;
            }
            if (HyProTechComponents.MACHINE != null) {
                MachineComponent legacy =
                        BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.MACHINE);
                if (legacy != null) {
                    AreaMachineComponent migrated = new AreaMachineComponent();
                    migrated.setMachineId(legacy.getMachineId());
                    migrated.setTier(legacy.getTier());
                    migrated.setProgress(legacy.getProgress());
                    migrated.setProgressMax(legacy.getProgressMax());
                    migrated.setEnabled(legacy.isEnabled());
                    migrated.setWorking(legacy.isWorking());
                    migrated.setLastAnimTier(legacy.getLastAnimTier());
                    BlockComponentCompat.put(world, pos.getX(), pos.getY(), pos.getZ(), machineType, migrated);
                    BlockComponentCompat.remove(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.MACHINE);
                    return migrated;
                }
            }
        }
        Ref<ChunkStore> resolvedRef = resolveBlockRef(world);
        Store<ChunkStore> chunkStore = world.getChunkStore().getStore();
        try {
            return chunkStore.getComponent(resolvedRef, machineType);
        } catch (IllegalStateException ignored) {
            return null;
        }
    }

    /** Persists machine state through a block reference or holder. */
    private void storeMachine(World world, AreaMachineComponent machine) {
        if (world == null || machine == null) {
            return;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            BlockComponentCompat.put(world, pos.getX(), pos.getY(), pos.getZ(), machineType, machine);
            return;
        }
        Store<ChunkStore> chunkStore = world.getChunkStore().getStore();
        Ref<ChunkStore> resolvedRef = resolveBlockRef(world);
        try {
            chunkStore.putComponent(resolvedRef, machineType, machine);
        } catch (IllegalStateException ignored) {
        }
    }

    /** Sends an action result message when the player is available. */
    private void sendPlayerMessage(Ref<EntityStore> playerRef, Store<EntityStore> store, String text) {
        if (store == null || playerRef == null) {
            return;
        }
        Player player = store.getComponent(playerEntityRef(playerRef), Player.getComponentType());
        if (player == null) {
            return;
        }
        PlayerRef target = store.getComponent(playerEntityRef(playerRef), PlayerRef.getComponentType());
        if (target != null) {
            target.sendMessage(Message.raw(text));
        }
    }

    private Ref<EntityStore> playerEntityRef(Ref<EntityStore> fallback) {
        Ref<EntityStore> ref = playerRef.getReference();
        return ref != null ? ref : fallback;
    }

    /** Finds the quarry reference in loaded chunks and caches its world position. */
    Vector3i resolveBlockPosition(World world) {
        if (world == null) {
            return null;
        }
        if (blockPosition != null) {
            return blockPosition;
        }
        Vector3i found = BlockComponentCompat.findBlockPosition(world, blockRef);
        if (found == null) {
            return null;
        }
        blockPosition = new Vector3i(found);
        return blockPosition;
    }

    /** Retrieves the world associated with the player's entity store. */
    private World getWorld(Store<EntityStore> store) {
        EntityStore entityStore = store == null ? null : store.getExternalData();
        return entityStore == null ? null : entityStore.getWorld();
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
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#GiveTorchButton",
                EventData.of("Action", "GiveTorch"));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#UpgradeButton",
                EventData.of("Action", ACTION_UPGRADE));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#TakeItemsButton",
                EventData.of("Action", ACTION_TAKE_ITEMS));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#QuarryToggleButton",
                EventData.of("Action", "ToggleEnabled"));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#QuarryReplaceToggleButton",
                EventData.of("Action", "ToggleReplace"));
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
