package HyProTechTeam.ui;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.UpgradePersistence;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.energy.SolarUpgradeConfig;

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
import com.hypixel.hytale.server.core.universe.world.chunk.BlockComponentChunk;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;

/** Displays solar panel status and handles tier upgrades. */
public class SolarPage extends InteractiveCustomUIPage<SolarUpgradeEvent> {
    private static final String ACTION_UPGRADE = "Upgrade";
    private static final long UPDATE_INTERVAL_MS = 250L;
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
    private Vector3i blockPosition;
    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastGeneration = Integer.MIN_VALUE;
    private int lastTier = Integer.MIN_VALUE;
    private String lastReqKey = "";
    private String lastButtonText = "";
    private long lastUpdateMs;

    public SolarPage(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType) {
        super(playerRef, CustomPageLifetime.CanDismiss, SolarUpgradeEvent.CODEC);
        this.blockRef = blockRef;
        this.energyType = energyType;
    }

    /** Returns the currently tracked block reference. */
    public Ref<ChunkStore> getBlockRef() {
        return blockRef;
    }

    /** Loads the layout, binds the upgrade button and populates the initial values. */
    @Override
    public void build(
            Ref<EntityStore> playerRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append("HyProTech_Solar.ui");
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#UpgradeButton",
                EventData.of("Action", ACTION_UPGRADE));

        World world = getWorld(store);
        ItemContainer inventory = getPlayerInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Handles the page's upgrade action. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerRef, Store<EntityStore> store, SolarUpgradeEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }
        if (!ACTION_UPGRADE.equalsIgnoreCase(data.getAction())) {
            return;
        }
        if (!handleUpgrade(playerRef, store)) {
            sendUpdate(new UICommandBuilder());
        }
    }

    /** Checks and consumes materials, updates the tier and queues a state-preserving block swap. */
    private boolean handleUpgrade(Ref<EntityStore> playerRef, Store<EntityStore> store) {
        World world = getWorld(store);
        if (world == null) {
            return false;
        }

        EnergyNodeComponent node = resolveNode(world);
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.SOLAR) {
            return false;
        }

        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return false;
        }

        MachineUpgradeAsset.TransitionPlan plan = MachineUpgradeAsset.planUpgrade(world, pos, 1);
        if (plan == null) {
            sendPlayerMessage(playerRef, store, "Solar panel is already at max tier.");
            return false;
        }

        ItemContainer inventory = getPlayerInventory(store);
        if (inventory == null) {
            return false;
        }

        List<MachineUpgradeAsset.ItemAmount> requirements = plan.getItems();
        List<ItemStack> stacks = new ArrayList<>(requirements.size());
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            String reqId = requirement.getItemId();
            int qty = requirement.getQuantity();
            if (reqId == null || reqId.isEmpty() || qty <= 0) {
                continue;
            }
            String matchedId = resolveMatchingInventoryItemId(inventory, reqId);
            stacks.add(new ItemStack(matchedId, qty));
        }

        // Check all requirements before attempting the inventory removal transaction.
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

        int nextTier = plan.getTargetTier();
        sendPlayerMessage(
                playerRef,
                store,
                "Upgraded solar panel to " + formatTierLabel(nextTier) + ".");
        update(node, true);
        return true;
    }

    /** Requests a throttled refresh of the displayed node values. */
    public void update(EnergyNodeComponent node) {
        update(node, false);
    }

    /** Sends changed values, allowing immediate refresh after an upgrade. */
    private void update(EnergyNodeComponent node, boolean force) {
        if (node == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (!force && lastUpdateMs != 0L && now - lastUpdateMs < UPDATE_INTERVAL_MS) {
            return;
        }

        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        Store<EntityStore> store = playerEntityRef == null ? null : playerEntityRef.getStore();
        World world = store == null ? null : getWorld(store);
        ItemContainer inventory = store == null ? null : getPlayerInventory(store);

        UICommandBuilder update = new UICommandBuilder();
        boolean changed = updateForNode(update, world, node, inventory);
        if (changed) {
            sendUpdate(update);
        } else if (force) {
            sendUpdate(new UICommandBuilder());
        }
        lastUpdateMs = now;
    }

    /** Populates the page from the world or displays placeholders for a missing node. */
    private boolean updateForWorld(UICommandBuilder update, World world, ItemContainer inventory) {
        if (world == null) {
            showNoNode(update);
            return true;
        }
        EnergyNodeComponent node = resolveNode(world);
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.SOLAR) {
            showNoNode(update);
            return true;
        }
        return updateForNode(update, world, node, inventory);
    }

    /** Updates tier, energy, configured output and upgrade requirements when they change. */
    private boolean updateForNode(UICommandBuilder update, World world, EnergyNodeComponent node, ItemContainer inventory) {
        boolean changed = false;

        Vector3i pos = resolveBlockPosition(world);
        String blockId = resolveLoadedBlockId(world, pos);
        MachineUpgradeAsset asset = resolveUpgradeAsset(blockId);
        int tier = resolveCurrentTier(asset, blockId, node);

        if (tier != lastTier) {
            update.set("#SolarTier.Text", "Tier: " + formatTierLabel(tier));
            lastTier = tier;
            changed = true;
        }

        int energy = node.getEnergy();
        int capacity = node.getCapacity();
        if (energy != lastEnergy || capacity != lastCapacity) {
            update.set("#SolarEnergy.Text",
                    "Energy: " + EnergyUnits.formatEnergyWithCapacity(energy, capacity));
            lastEnergy = energy;
            lastCapacity = capacity;
            changed = true;
        }

        int generation = node.getGeneration();
        if (generation != lastGeneration) {
            update.set("#SolarGeneration.Text",
                    "Output: " + EnergyUnits.formatWatts(generation));
            lastGeneration = generation;
            changed = true;
        }

        String reqKey = updateUpgradePanel(update, asset, tier, inventory);
        if (!reqKey.equals(lastReqKey)) {
            lastReqKey = reqKey;
            changed = true;
        }

        return changed;
    }

    /** Displays the next tier and compares required materials with the player's inventory. */
    private String updateUpgradePanel(
            UICommandBuilder update,
            MachineUpgradeAsset asset,
            int tier,
            ItemContainer inventory) {
        int nextTier = tier + 1;
        boolean hasNextTier = asset != null && asset.canUpgradeTo(nextTier);
        String nextBlockId = hasNextTier ? asset.resolveBlockIdForTier(nextTier) : null;
        BlockType nextBlockType = nextBlockId == null ? null : BlockType.getAssetMap().getAsset(nextBlockId);
        if (nextBlockType == null || nextBlockType == BlockType.EMPTY) {
            hasNextTier = false;
        }

        String nextText = hasNextTier
                ? "Next: " + formatTierLabel(nextTier)
                : "Next: Max";
        update.set("#SolarNextTier.Text", nextText);

        String statsText = hasNextTier
                ? buildNextTierStatsFromPrototype(nextBlockType)
                : "Max tier reached.";
        update.set("#SolarUpgradeStats.Text", statsText);

        List<MachineUpgradeAsset.ItemAmount> requirements =
                hasNextTier ? asset.getUpgradeRequirements(nextTier, 1) : List.of();
        int visibleCount = Math.min(requirements.size(), UPGRADE_ROW_IDS.length);
        int[] owned = new int[visibleCount];
        boolean canUpgrade = hasNextTier && inventory != null;
        StringBuilder reqKey = new StringBuilder();
        for (int i = 0; i < visibleCount; i++) {
            MachineUpgradeAsset.ItemAmount requirement = requirements.get(i);
            String reqId = requirement == null ? "" : requirement.getItemId();
            int requiredQty = requirement == null ? 0 : Math.max(0, requirement.getQuantity());
            owned[i] = inventory == null ? 0 : countItem(inventory, reqId);
            if (owned[i] < requiredQty) {
                canUpgrade = false;
            }
            reqKey.append(reqId)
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
                String reqId = requirement == null ? "" : requirement.getItemId();
                int requiredQty = requirement == null ? 0 : Math.max(0, requirement.getQuantity());
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(reqId));
                update.set(UPGRADE_NAME_IDS[i] + ".Text", UiItemIds.resolveItemDisplayName(reqId));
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

    private String buildNextTierStatsFromPrototype(BlockType targetType) {
        int capacity = 0;
        int generation = 0;
        if (targetType != null && energyType != null) {
            Holder<ChunkStore> proto = targetType.getBlockEntity();
            if (proto != null) {
                EnergyNodeComponent protoEnergy = proto.getComponent(energyType);
                if (protoEnergy != null) {
                    capacity = protoEnergy.getCapacity();
                    generation = protoEnergy.getGeneration();
                }
            }
        }
        return "Capacity: " + capacity + " J | Output: " + EnergyUnits.formatWatts(generation);
    }

    /** Clears the display when no solar panel node is available. */
    private void showNoNode(UICommandBuilder update) {
        update.set("#SolarTier.Text", "Tier: -");
        update.set("#SolarEnergy.Text", "Energy: -");
        update.set("#SolarGeneration.Text", "Output: -");
        update.set("#SolarNextTier.Text", "Next: -");
        update.set("#SolarUpgradeStats.Text", "");
        update.set("#UpgradeButton.Text", "No Panel");
        update.set("#UpgradeReqEmpty.Text", "No solar panel found.");
        update.set("#UpgradeReqEmpty.Visible", true);
        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", false);
            update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
            update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
            update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
        }
    }

    private MachineUpgradeAsset resolveUpgradeAsset(String blockId) {
        if (blockId != null && !blockId.isEmpty()) {
            MachineUpgradeAsset byBlock = MachineUpgradeAsset.findForBlockId(blockId);
            if (byBlock != null) {
                return byBlock;
            }
        }
        return MachineUpgradeAsset.findByBaseBlockId(HyProTechIds.BLOCK_SOLAR_PANEL);
    }

    private int resolveCurrentTier(MachineUpgradeAsset asset, String blockId, EnergyNodeComponent node) {
        if (asset != null && blockId != null && !blockId.isEmpty()) {
            int parsed = asset.resolveTierFromBlockId(blockId);
            if (parsed >= 0) {
                return parsed;
            }
        }
        return node == null ? 0 : Math.max(0, node.getSolarTier());
    }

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

    /** Retrieves the player's storage inventory for upgrade checks. */
    private ItemContainer getPlayerInventory(Store<EntityStore> store) {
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
        Inventory inventory = player.getInventory();
        return inventory == null ? null : inventory.getCombinedHotbarFirst();
    }

    /** Totals matching item quantities across storage slots. */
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

    private static String resolveMatchingInventoryItemId(ItemContainer container, String targetItemId) {
        if (container == null || targetItemId == null || targetItemId.isEmpty()) {
            return targetItemId;
        }
        short capacity = container.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            String actualId = stack.getItemId();
            if (actualId != null && actualId.equalsIgnoreCase(targetItemId)) {
                return actualId;
            }
        }
        return targetItemId;
    }

    /** Formats an ingredient ID as a readable requirement label. */
    private String formatRequirementName(String itemId) {
        if (itemId == null) {
            return "";
        }
        String name = itemId;
        String prefix = "Ingredient_Bar_";
        if (name.startsWith(prefix)) {
            name = name.substring(prefix.length()) + " Ingot";
        }
        return name.replace('_', ' ');
    }

    /** Refreshes the component reference if the block was replaced during an upgrade. */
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

    /** Looks up the node by position, then falls back to the component reference. */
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

    /** Sends an upgrade result message if the player is available. */
    private void sendPlayerMessage(Ref<EntityStore> playerRef, Store<EntityStore> store, String text) {
        Player player = store.getComponent(playerRef, Player.getComponentType());
        if (player == null) {
            return;
        }
        com.hypixel.hytale.server.core.universe.PlayerRef target =
                store.getComponent(playerRef, com.hypixel.hytale.server.core.universe.PlayerRef.getComponentType());
        if (target != null) {
            target.sendMessage(Message.raw(text));
        }
    }

    /** Retrieves the world associated with the player's entity store. */
    private World getWorld(Store<EntityStore> store) {
        if (store == null) {
            return null;
        }
        EntityStore entityStore = store.getExternalData();
        return entityStore == null ? null : entityStore.getWorld();
    }

    /** Finds the reference in loaded chunks and caches its world coordinates. */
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
}
