package HyProTechTeam.ui;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.HyProTechComponents;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.UpgradePersistence;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.machine.AreaMachineComponent;
import HyProTechTeam.machine.MachineComponent;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Component;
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

/**
 * Base interactive UI page for all HyProTech machines.
 * Handles world/block resolution, ECS component access, and data-driven tier upgrades.
 */
public abstract class GenericMachineUi<T> extends InteractiveCustomUIPage<T> {
    protected static final String ACTION_UPGRADE = "Upgrade";
    protected static final String ACTION_TOGGLE_ENABLED = "ToggleEnabled";

    protected static final String[] UPGRADE_ROW_IDS = {
            "#UpgradeReqRow1",
            "#UpgradeReqRow2",
            "#UpgradeReqRow3",
            "#UpgradeReqRow4"
    };
    protected static final String[] UPGRADE_SLOT_IDS = {
            "#UpgradeReqSlot1",
            "#UpgradeReqSlot2",
            "#UpgradeReqSlot3",
            "#UpgradeReqSlot4"
    };
    protected static final String[] UPGRADE_NAME_IDS = {
            "#UpgradeReqName1",
            "#UpgradeReqName2",
            "#UpgradeReqName3",
            "#UpgradeReqName4"
    };
    protected static final String[] UPGRADE_QTY_IDS = {
            "#UpgradeReqQty1",
            "#UpgradeReqQty2",
            "#UpgradeReqQty3",
            "#UpgradeReqQty4"
    };

    protected Ref<ChunkStore> blockRef;
    protected Vector3i blockPosition;

    private String lastUpgradeStateKey = "";

    protected GenericMachineUi(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            BuilderCodec<T> eventCodec) {
        super(playerRef, CustomPageLifetime.CanDismiss, eventCodec);
        this.blockRef = blockRef;
    }

    /** Returns the currently tracked block component reference. */
    public Ref<ChunkStore> getBlockRef() {
        return blockRef;
    }

    /** Records the world position supplied when opening the UI page. */
    public void setBlockPosition(Vector3i blockPosition) {
        if (blockPosition == null) {
            this.blockPosition = null;
            return;
        }
        this.blockPosition = new Vector3i(blockPosition);
    }

    /** Optional fallback base block ID if the block in world cannot be resolved yet. */
    protected String getDefaultBaseBlockId() {
        return null;
    }

    /** Selector for the current tier label (e.g. "#QuarryTier" or "#CrusherTier"). */
    protected String getTierLabelSelector() {
        return "#MachineTier";
    }

    /** Selector for the next tier label (e.g. "#QuarryNextTier" or "#CrusherNextTier"). */
    protected String getNextTierLabelSelector() {
        return "#NextTier";
    }

    /** Selector for the next tier stats preview label. */
    protected String getUpgradeStatsSelector() {
        return "#UpgradeStats";
    }

    /** Selector for the upgrade action button. */
    protected String getUpgradeButtonSelector() {
        return "#UpgradeButton";
    }

    /** Selector for the empty requirements label when max tier is reached. */
    protected String getUpgradeEmptySelector() {
        return "#UpgradeReqEmpty";
    }

    /**
     * Formats the stats preview string for the target tier using its block prototype.
     * Subclasses override this to read machine-specific stats from {@code targetPrototype}.
     */
    protected abstract String buildNextTierStatsText(
            BlockType targetType,
            Holder<ChunkStore> targetPrototype,
            MachineUpgradeAsset asset,
            int nextTier);

    /** Returns a human-readable tier label matching HyProTech UI conventions. */
    protected String formatTierName(int tier) {
        return tier <= 0 ? "Basic" : "Tier " + tier;
    }

    /** Binds the standard upgrade button click action. */
    protected void bindUpgradeButton(UIEventBuilder uiEventBuilder) {
        if (uiEventBuilder == null) {
            return;
        }
        String selector = getUpgradeButtonSelector();
        if (selector == null || selector.isEmpty()) {
            return;
        }
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                selector,
                EventData.of("Action", ACTION_UPGRADE));
    }

    /** Initializes upgrade panel widgets to a safe default state before world data arrives. */
    protected void initUpgradePanelDefaults(UICommandBuilder update) {
        if (update == null) {
            return;
        }
        setLabelText(update, getTierLabelSelector(), "Tier: " + formatTierName(0));
        setLabelText(update, getNextTierLabelSelector(), "Next: Max");
        setLabelText(update, getUpgradeStatsSelector(), "");
        setLabelText(update, getUpgradeButtonSelector(), "Max Tier");
        String emptySelector = getUpgradeEmptySelector();
        if (emptySelector != null && !emptySelector.isEmpty()) {
            setLabelText(update, emptySelector, "No further upgrades.");
            update.set(emptySelector + ".Visible", true);
        }
        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", false);
            update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
            update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
            update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
        }
    }

    /** Resolves the upgrade asset from the loaded world block or falls back to base block ID. */
    protected MachineUpgradeAsset resolveUpgradeAsset(World world) {
        String blockId = resolveLoadedBlockId(world);
        if (blockId != null && !blockId.isEmpty()) {
            MachineUpgradeAsset byBlock = MachineUpgradeAsset.findForBlockId(blockId);
            if (byBlock != null) {
                return byBlock;
            }
        }
        String fallbackBaseId = getDefaultBaseBlockId();
        if (fallbackBaseId == null || fallbackBaseId.isEmpty()) {
            return null;
        }
        return MachineUpgradeAsset.findByBaseBlockId(fallbackBaseId);
    }

    /** Resolves current tier from the loaded block ID, falling back to component tier. */
    protected int resolveCurrentTier(World world, MachineUpgradeAsset asset, int fallbackComponentTier) {
        String blockId = resolveLoadedBlockId(world);
        if (blockId != null && !blockId.isEmpty()) {
            MachineUpgradeAsset targetAsset = asset != null ? asset : MachineUpgradeAsset.findForBlockId(blockId);
            if (targetAsset != null) {
                int resolved = targetAsset.resolveTierFromBlockId(blockId);
                if (resolved >= 0) {
                    return resolved;
                }
            }
        }
        return Math.max(0, fallbackComponentTier);
    }

    /**
     * Reconciles stored machine tier with the actual world block ID and updates the upgrade panel.
     * Returns {@code true} if any upgrade UI element changed.
     */
    protected boolean updateUpgradePanel(
            UICommandBuilder update,
            World world,
            ItemContainer playerInventory,
            boolean force) {
        if (update == null || world == null) {
            return false;
        }

        String currentBlockId = resolveLoadedBlockId(world);
        MachineUpgradeAsset asset = resolveUpgradeAsset(world);

        int componentTier = resolveStoredComponentTier(world);
        int currentTier = resolveCurrentTier(world, asset, componentTier);
        if ( componentTier != currentTier ) {
            reconcileComponentTiers(world, currentTier);
        }

        MachineUpgradeAsset.TransitionPlan plan =
                asset == null ? null : asset.planUpgradeFromTier(currentTier, 1);

        boolean hasNextTier = plan != null;
        int nextTier = hasNextTier ? plan.getTargetTier() : currentTier;

        String targetBlockId = hasNextTier ? plan.getTargetBlockId() : null;
        BlockType targetBlockType = resolveBlockTypeById(targetBlockId);
        if (targetBlockType == null || targetBlockType == BlockType.EMPTY) {
            hasNextTier = false;
            targetBlockType = null;
        }

        Holder<ChunkStore> targetPrototype =
                targetBlockType == null ? null : targetBlockType.getBlockEntity();

        String statsText = hasNextTier
                ? buildNextTierStatsText(targetBlockType, targetPrototype, asset, nextTier)
                : "Max tier reached.";
        if (statsText == null) {
            statsText = "";
        }

        List<MachineUpgradeAsset.ItemAmount> requirements =
                hasNextTier && plan.getItems() != null ? plan.getItems() : List.of();
        int visibleCount = Math.min(requirements.size(), UPGRADE_ROW_IDS.length);
        int[] ownedCounts = new int[visibleCount];
        boolean canUpgrade = hasNextTier && playerInventory != null;

        StringBuilder stateKey = new StringBuilder();
        stateKey.append(currentBlockId == null ? "" : currentBlockId)
                .append("|t=").append(currentTier)
                .append("|next=").append(hasNextTier ? nextTier : -1)
                .append("|stats=").append(statsText);

        for (int i = 0; i < visibleCount; i++) {
            MachineUpgradeAsset.ItemAmount req = requirements.get(i);
            String reqItemId = req == null ? null : req.getItemId();
            int reqQty = req == null ? 0 : Math.max(0, req.getQuantity());
            int owned = (playerInventory == null || reqItemId == null || reqItemId.isEmpty())
                    ? 0
                    : countItemIgnoreCase(playerInventory, reqItemId);
            ownedCounts[i] = owned;
            if (owned < reqQty) {
                canUpgrade = false;
            }
            stateKey.append('|')
                    .append(reqItemId == null ? "" : reqItemId)
                    .append(':')
                    .append(owned)
                    .append('/')
                    .append(reqQty);
        }

        String buttonText = hasNextTier
                ? (canUpgrade ? "Upgrade" : "Missing Items")
                : "Max Tier";
        stateKey.append("|btn=").append(buttonText);

        String fullKey = stateKey.toString();
        if (!force && fullKey.equals(lastUpgradeStateKey)) {
            return false;
        }
        lastUpgradeStateKey = fullKey;

        setLabelText(update, getTierLabelSelector(), "Tier: " + formatTierName(currentTier));
        setLabelText(
                update,
                getNextTierLabelSelector(),
                hasNextTier ? "Next: " + formatTierName(nextTier) : "Next: Max");
        setLabelText(update, getUpgradeStatsSelector(), statsText);
        setLabelText(update, getUpgradeButtonSelector(), buttonText);

        String emptySelector = getUpgradeEmptySelector();
        if (emptySelector != null && !emptySelector.isEmpty()) {
            update.set(emptySelector + ".Text", "No further upgrades.");
            update.set(emptySelector + ".Visible", !hasNextTier);
        }

        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            boolean visible = hasNextTier && i < visibleCount;
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", visible);
            if (!visible) {
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
                update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
                update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
                continue;
            }
            MachineUpgradeAsset.ItemAmount req = requirements.get(i);
            String reqItemId = req == null ? "" : req.getItemId();
            int reqQty = req == null ? 0 : Math.max(0, req.getQuantity());
            update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(reqItemId));
            update.set(UPGRADE_NAME_IDS[i] + ".Text", UiItemIds.resolveItemDisplayName(reqItemId));
            update.set(UPGRADE_QTY_IDS[i] + ".Text", ownedCounts[i] + "/" + reqQty);
        }

        return true;
    }

    /**
     * Validates upgrade requirements, resolves exact inventory item IDs (case-insensitive),
     * consumes items, and executes the tier transition via {@link UpgradePersistence}.
     */
    protected boolean executeUpgrade(Ref<EntityStore> playerEntityRef, Store<EntityStore> store) {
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

        MachineUpgradeAsset.TransitionPlan plan = MachineUpgradeAsset.planUpgrade(world, pos, 1);
        if (plan == null) {
            sendPlayerMessage(playerEntityRef, store, "Machine cannot be upgraded further.");
            return false;
        }

        ItemContainer inventory = getCombinedInventory(store);
        if (inventory == null) {
            return false;
        }

        List<MachineUpgradeAsset.ItemAmount> requirements = plan.getItems();
        int visibleCount = requirements == null
                ? 0
                : Math.min(requirements.size(), UPGRADE_ROW_IDS.length);

        List<ItemStack> requiredStacks = new ArrayList<>(visibleCount);
        for (int i = 0; i < visibleCount; i++) {
            MachineUpgradeAsset.ItemAmount req = requirements.get(i);
            if (req == null
                    || req.getItemId() == null
                    || req.getItemId().isEmpty()
                    || req.getQuantity() <= 0) {
                continue;
            }
            int qty = req.getQuantity();
            if (countItemIgnoreCase(inventory, req.getItemId()) < qty) {
                sendPlayerMessage(playerEntityRef, store, "Missing upgrade materials.");
                return false;
            }
            String actualItemId = resolveMatchingInventoryItemId(inventory, req.getItemId());
            if (actualItemId == null) {
                sendPlayerMessage(playerEntityRef, store, "Missing upgrade materials.");
                return false;
            }
            requiredStacks.add(new ItemStack(actualItemId, qty));
        }

        if (!requiredStacks.isEmpty()) {
            if (!inventory.canRemoveItemStacks(requiredStacks)) {
                sendPlayerMessage(playerEntityRef, store, "Missing upgrade materials.");
                return false;
            }
            ListTransaction<ItemStackTransaction> tx = inventory.removeItemStacks(requiredStacks);
            if (tx == null || !tx.succeeded()) {
                sendPlayerMessage(playerEntityRef, store, "Upgrade failed.");
                return false;
            }
        }

        boolean transitioned = UpgradePersistence.executeTierTransition(world, pos, plan);
        if (!transitioned) {
            if (!requiredStacks.isEmpty()) {
                inventory.addItemStacks(requiredStacks);
            }
            sendPlayerMessage(playerEntityRef, store, "Upgrade failed.");
            return false;
        }

        lastUpgradeStateKey = "";
        sendPlayerMessage(
                playerEntityRef,
                store,
                "Upgraded to " + formatTierName(plan.getTargetTier()) + ".");
        return true;
    }

    private int resolveStoredComponentTier(World world) {
        if (world == null) {
            return 0;
        }
        AreaMachineComponent areaMachine = resolveAreaMachine(world);
        if (areaMachine != null) {
            return Math.max(0, areaMachine.getTier());
        }
        MachineComponent machine = resolveMachine(world);
        if (machine != null) {
            return Math.max(0, machine.getTier());
        }
        return 0;
    }

    /** Ensures live machine components reflect the block's resolved tier. */
    private void reconcileComponentTiers(World world, int resolvedTier) {
        if (world == null || resolvedTier < 0) {
            return;
        }
        AreaMachineComponent areaMachine = resolveAreaMachine(world);
        if (areaMachine != null) {
            if (areaMachine.getTier() != resolvedTier) {
                areaMachine.setTier(resolvedTier);
                storeAreaMachine(world, areaMachine);
            }
            return;
        }
        MachineComponent machine = resolveMachine(world);
        if (machine != null && machine.getTier() != resolvedTier) {
            machine.setTier(resolvedTier);
            storeMachine(world, machine);
        }
    }

    /** Resolves the world from the player's entity store. */
    protected World getWorld(Store<EntityStore> store) {
        if (store == null) {
            return null;
        }
        EntityStore entityStore = store.getExternalData();
        return entityStore == null ? null : entityStore.getWorld();
    }

    /** Resolves and caches the block's world position from {@code blockRef}. */
    protected Vector3i resolveBlockPosition(World world) {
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

    /** Refreshes {@code blockRef} from the chunk section after a block swap. */
    protected Ref<ChunkStore> resolveBlockRef(World world) {
        if (world == null) {
            return blockRef;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return blockRef;
        }
        Ref<ChunkStore> currentRef =
                BlockComponentCompat.blockReference(world, pos.getX(), pos.getY(), pos.getZ());
        if (currentRef != null && currentRef.isValid()) {
            if (blockRef == null || !blockRef.isValid() || currentRef.getIndex() != blockRef.getIndex()) {
                blockRef = currentRef;
            }
        }
        return blockRef;
    }

    /**
     * Reads the current block type strictly through a loaded-chunk check (API 0.7.5).
     */
    protected BlockType resolveLoadedBlockType(World world) {
        if (world == null) {
            return null;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return null;
        }
        return accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Reads the current block ID strictly through a loaded-chunk check (API 0.7.5). */
    protected String resolveLoadedBlockId(World world) {
        BlockType blockType = resolveLoadedBlockType(world);
        return blockType == null ? null : blockType.getId();
    }

    /** Looks up a {@link BlockType} by its flat asset ID. */
    protected static BlockType resolveBlockTypeById(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return null;
        }
        int index = BlockType.getAssetMap().getIndex(blockId);
        if (index == Integer.MIN_VALUE) {
            return null;
        }
        return BlockType.getAssetMap().getAsset(index);
    }

    /** Reads any block component by position with fallback to the tracked {@link Ref}. */
    protected <C extends Component<ChunkStore>> C resolveBlockComponent(
            World world,
            ComponentType<ChunkStore, C> componentType) {
        if (world == null || componentType == null) {
            return null;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            if (BlockAccessor.loaded(world, chunkIndex) != null) {
                C component = BlockComponentCompat.get(
                        world,
                        pos.getX(),
                        pos.getY(),
                        pos.getZ(),
                        componentType);
                if (component != null) {
                    return component;
                }
            }
        }
        Ref<ChunkStore> resolvedRef = resolveBlockRef(world);
        if (resolvedRef == null || !resolvedRef.isValid()) {
            return null;
        }
        ChunkStore chunkStore = world.getChunkStore();
        Store<ChunkStore> store = chunkStore == null ? null : chunkStore.getStore();
        if (store == null) {
            return null;
        }
        try {
            return store.getComponent(resolvedRef, componentType);
        } catch (IllegalStateException ignored) {
            return null;
        }
    }

    /** Persists a block component by position (if chunk is loaded) or via {@link Ref}. */
    protected <C extends Component<ChunkStore>> void storeBlockComponent(
            World world,
            ComponentType<ChunkStore, C> componentType,
            C value) {
        if (world == null || componentType == null || value == null) {
            return;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos != null) {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            if (BlockAccessor.loaded(world, chunkIndex) != null) {
                BlockComponentCompat.put(
                        world,
                        pos.getX(),
                        pos.getY(),
                        pos.getZ(),
                        componentType,
                        value);
                return;
            }
        }
        Ref<ChunkStore> resolvedRef = resolveBlockRef(world);
        if (resolvedRef == null || !resolvedRef.isValid()) {
            return;
        }
        ChunkStore chunkStore = world.getChunkStore();
        Store<ChunkStore> store = chunkStore == null ? null : chunkStore.getStore();
        if (store == null) {
            return;
        }
        try {
            store.putComponent(resolvedRef, componentType, value);
        } catch (IllegalStateException ignored) {
            // Reference may be stale right after a tier swap.
        }
    }

    protected EnergyNodeComponent resolveEnergyNode(World world) {
        return resolveBlockComponent(world, HyProTechComponents.ENERGY);
    }

    protected void storeEnergyNode(World world, EnergyNodeComponent node) {
        storeBlockComponent(world, HyProTechComponents.ENERGY, node);
    }

    /** Resolves the machine component by position, falling back to the current reference. */
    protected MachineComponent resolveMachine(World world) {
        return resolveBlockComponent(world, HyProTechComponents.MACHINE);
    }

    /** Persists machine state through a live reference or chunk holder. */
    protected void storeMachine(World world, MachineComponent machine) {
        storeBlockComponent(world, HyProTechComponents.MACHINE, machine);
    }

    protected AreaMachineComponent resolveAreaMachine(World world) {
        if (world == null || HyProTechComponents.AREA_MACHINE == null) {
            return null;
        }
        AreaMachineComponent area = resolveBlockComponent(world, HyProTechComponents.AREA_MACHINE);
        if (area != null) {
            return area;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null || HyProTechComponents.MACHINE == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        MachineComponent legacy =
                BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.MACHINE);
        if (legacy == null) {
            return null;
        }
        AreaMachineComponent migrated = new AreaMachineComponent();
        migrated.setMachineId(legacy.getMachineId());
        migrated.setTier(legacy.getTier());
        migrated.setProgress(legacy.getProgress());
        migrated.setProgressMax(legacy.getProgressMax());
        migrated.setEnabled(legacy.isEnabled());
        migrated.setWorking(legacy.isWorking());
        migrated.setLastAnimTier(legacy.getLastAnimTier());
        BlockComponentCompat.put(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.AREA_MACHINE, migrated);
        BlockComponentCompat.remove(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.MACHINE);
        return migrated;
    }

    protected void storeAreaMachine(World world, AreaMachineComponent areaMachine) {
        storeBlockComponent(world, HyProTechComponents.AREA_MACHINE, areaMachine);
    }

    /** Retrieves the player's full {@link Inventory}. */
    protected Inventory getPlayerInventoryFull(Store<EntityStore> store) {
        if (store == null || playerRef == null) {
            return null;
        }
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null || !playerEntityRef.isValid()) {
            return null;
        }
        Player player = store.getComponent(playerEntityRef, Player.getComponentType());
        return player == null ? null : player.getInventory();
    }

    /** Retrieves the player's combined inventory in hotbar-first order. */
    protected ItemContainer getCombinedInventory(Store<EntityStore> store) {
        Inventory inventory = getPlayerInventoryFull(store);
        if (inventory == null) {
            return null;
        }
        ItemContainer combined = inventory.getCombinedHotbarFirst();
        if (combined == null) {
            combined = inventory.getCombinedStorageFirst();
        }
        return combined;
    }

    /** Counts matching items in a container using case-insensitive ID comparison. */
    protected int countItemIgnoreCase(ItemContainer container, String itemId) {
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
            String stackId = stack.getItemId();
            if (stackId != null && itemId.equalsIgnoreCase(stackId)) {
                total += stack.getQuantity();
            }
        }
        return total;
    }

    /** Finds the exact inventory item ID matching {@code itemId} ignoring case. */
    protected String resolveMatchingInventoryItemId(ItemContainer container, String itemId) {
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

    /** Sends a raw chat feedback message to the player when available. */
    protected void sendPlayerMessage(Ref<EntityStore> playerEntityRef, Store<EntityStore> store, String text) {
        if (store == null || text == null) {
            return;
        }
        Ref<EntityStore> targetEntityRef = playerEntityRef;
        if (playerRef != null && playerRef.getReference() != null && playerRef.getReference().isValid()) {
            targetEntityRef = playerRef.getReference();
        }
        if (targetEntityRef == null || !targetEntityRef.isValid()) {
            return;
        }
        Player player = store.getComponent(targetEntityRef, Player.getComponentType());
        if (player == null) {
            return;
        }
        PlayerRef ref = player.getPlayerRef();
        if (ref != null) {
            ref.sendMessage(Message.raw(text));
        }
    }

    protected static void setLabelText(UICommandBuilder update, String selector, String text) {
        if (update == null || selector == null || selector.isEmpty()) {
            return;
        }
        update.set(selector + ".Text", text == null ? "" : text);
    }
}
