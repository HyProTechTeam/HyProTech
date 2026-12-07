package HyProTechTeam.ui;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.BlockIdUtil;
import HyProTechTeam.ChunkCompat;
import HyProTechTeam.HyProTechComponents;
import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.UpgradePersistence;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergySide;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.item.ItemNodeComponent;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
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
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/** Displays and upgrades an entire connected energy or item cable network. */
public class CableUpgradePage extends InteractiveCustomUIPage<CableUpgradeEvent> {
    /** Selects whether the page upgrades energy cables or item cables. */
    public enum CableType {
        ENERGY,
        ITEM
    }

    private static final String ACTION_UPGRADE = "Upgrade";
    private static final String ACTION_PICKUP_NETWORK = "PickupNetwork";
    private static final int DEFAULT_MAX_STACK = 100;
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
    // Contributions are held in memory per world, cable type and selected network anchor.
    private static final Map<World, Map<UpgradeKey, UpgradeProgress>> UPGRADE_QUEUE = new WeakHashMap<>();

    private final Vector3i targetPos;
    private final CableType cableType;
    private boolean confirmPickupArmed;

    public CableUpgradePage(PlayerRef playerRef, Vector3i targetPos, CableType cableType) {
        super(playerRef, CustomPageLifetime.CanDismiss, CableUpgradeEvent.CODEC);
        this.targetPos = targetPos;
        this.cableType = cableType == null ? CableType.ENERGY : cableType;
    }

    /** Loads the layout, binds its upgrade action and displays the current network. */
    @Override
    public void build(
            Ref<EntityStore> playerRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append("HyProTech_CableUpgrade.ui");
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#UpgradeButton",
                EventData.of("Action", ACTION_UPGRADE));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#PickupNetworkButton",
                EventData.of("Action", ACTION_PICKUP_NETWORK));
        World world = getWorld(store);
        ItemContainer inventory = getPlayerInventory(store);
        refresh(uiCommandBuilder, world, inventory);
    }

    /** Routes an upgrade request to the energy or item network handler. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerRef, Store<EntityStore> store, CableUpgradeEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }
        World world = getWorld(store);
        if (world == null) {
            return;
        }

        String action = data.getAction();
        if (ACTION_PICKUP_NETWORK.equalsIgnoreCase(action)) {
            handlePickupNetwork(playerRef, store, world);
            return;
        }

        if (!ACTION_UPGRADE.equalsIgnoreCase(action)) {
            return;
        }

        confirmPickupArmed = false;
        if (cableType == CableType.ENERGY) {
            handleEnergyUpgrade(playerRef, store, world);
        } else {
            handleItemUpgrade(playerRef, store, world);
        }
    }

    private void handlePickupNetwork(
            Ref<EntityStore> playerRef,
            Store<EntityStore> store,
            World world) {
        if (targetPos == null) {
            return;
        }

        MachineUpgradeAsset asset = resolveUpgradeAsset();
        List<CableBlockEntry> entries = new ArrayList<>();
        Vector3i anchor = null;

        if (cableType == CableType.ENERGY) {
            EnergyNetworkSnapshot snapshot = collectEnergyNetwork(world, asset);
            if (snapshot == null || snapshot.cables.isEmpty()) {
                sendPlayerMessage(playerRef, store, "No cable network found.");
                refreshAndSend(store, world);
                return;
            }
            anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
            for (EnergyCableEntry cable : snapshot.cables) {
                if (cable.position != null) {
                    entries.add(new CableBlockEntry(cable.position, cable.tier));
                }
            }
        } else {
            ItemNetworkSnapshot snapshot = collectItemNetwork(world, asset);
            if (snapshot == null || snapshot.cables.isEmpty()) {
                sendPlayerMessage(playerRef, store, "No cable network found.");
                refreshAndSend(store, world);
                return;
            }
            anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
            for (ItemCableEntry cable : snapshot.cables) {
                if (cable.position != null) {
                    entries.add(new CableBlockEntry(cable.position, cable.tier));
                }
            }
        }

        if (entries.isEmpty()) {
            sendPlayerMessage(playerRef, store, "No cable network found.");
            refreshAndSend(store, world);
            return;
        }

        if (!confirmPickupArmed) {
            confirmPickupArmed = true;
            sendPlayerMessage(playerRef, store, "Click again to pick up " + entries.size() + " cables.");
            refreshAndSend(store, world);
            return;
        }

        confirmPickupArmed = false;
        final Vector3i dropPos = new Vector3i(targetPos);
        final Vector3i queueAnchor = new Vector3i(anchor);
        final CableType currentType = cableType;
        final String fallbackBaseId = currentType == CableType.ENERGY
                ? HyProTechIds.BLOCK_ENERGY_CABLE
                : HyProTechIds.BLOCK_ITEM_CABLE;

        world.execute(() -> {
            Map<String, Integer> itemCounts = new LinkedHashMap<>();
            LongOpenHashSet dirtyChunks = new LongOpenHashSet();
            int removedCount = 0;

            for (CableBlockEntry entry : entries) {
                Vector3i pos = entry.position;
                long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
                BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
                if (accessor == null) {
                    continue;
                }
                BlockType current = accessor.getBlockType(pos.getX(), pos.getY(), pos.getZ());
                if (current == null || current == BlockType.EMPTY || current.getId() == null) {
                    continue;
                }
                String currentId = current.getId();
                if (asset != null) {
                    if (!asset.matchesBlockId(currentId)) {
                        continue;
                    }
                } else if (!BlockIdUtil.isIdOrState(currentId, fallbackBaseId)) {
                    continue;
                }

                String resolvedBlockId = asset != null
                        ? asset.resolveBlockIdForTier(entry.tier)
                        : MachineUpgradeAsset.extractCleanBlockId(currentId);
                if (resolvedBlockId == null || resolvedBlockId.isEmpty()) {
                    resolvedBlockId = fallbackBaseId;
                }
                String dropItemId = resolveDropItemId(resolvedBlockId);
                if (dropItemId != null && !dropItemId.isEmpty()) {
                    itemCounts.merge(dropItemId, 1, Integer::sum);
                }

                accessor.setBlock(pos.getX(), pos.getY(), pos.getZ(), BlockType.EMPTY);
                clearBlockComponentsAt(world, pos);
                dirtyChunks.add(chunkIndex);
                removedCount++;
            }

            for (long chunkIndex : dirtyChunks) {
                UpgradePersistence.cleanupInvalidChunkReferences(world, chunkIndex);
            }

            if (removedCount > 0) {
                clearUpgradeProgress(world, currentType, queueAnchor);
                List<ItemStack> stacks = buildStackedDrops(itemCounts);
                UpgradePersistence.spawnDropsAt(world, stacks, dropPos);
            }
        });

        sendPlayerMessage(playerRef, store, "Picked up " + entries.size() + " cables.");
        close();
    }

    private static String resolveDropItemId(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return null;
        }
        int blockIndex = BlockType.getAssetMap().getIndex(blockId);
        if (blockIndex != Integer.MIN_VALUE) {
            BlockType blockType = BlockType.getAssetMap().getAsset(blockIndex);
            if (blockType != null) {
                Item item = blockType.getItem();
                if (item != null && item.getId() != null && !item.getId().isEmpty()) {
                    return item.getId();
                }
            }
        }
        return MachineUpgradeAsset.extractCleanBlockId(blockId);
    }

    private static List<ItemStack> buildStackedDrops(Map<String, Integer> itemCounts) {
        if (itemCounts == null || itemCounts.isEmpty()) {
            return List.of();
        }
        List<ItemStack> result = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : itemCounts.entrySet()) {
            String itemId = entry.getKey();
            int remaining = entry.getValue() == null ? 0 : entry.getValue();
            if (itemId == null || itemId.isEmpty() || remaining <= 0) {
                continue;
            }
            int maxStack = resolveMaxStack(itemId);
            while (remaining > 0) {
                int batch = Math.min(remaining, maxStack);
                result.add(new ItemStack(itemId, batch));
                remaining -= batch;
            }
        }
        return result;
    }

    private static int resolveMaxStack(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return DEFAULT_MAX_STACK;
        }
        Item item = Item.getAssetMap().getAsset(itemId);
        if (item != null && item.getMaxStack() > 0) {
            return item.getMaxStack();
        }
        return DEFAULT_MAX_STACK;
    }

    private static void clearBlockComponentsAt(World world, Vector3i pos) {
        if (world == null || pos == null) {
            return;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        BlockComponentCompat.ChunkView view = BlockComponentCompat.ChunkView.of(world, chunkIndex);
        if (view == null) {
            return;
        }
        int blockIndex = BlockComponentCompat.index(
                ChunkUtil.localCoordinate((long) pos.getX()),
                pos.getY(),
                ChunkUtil.localCoordinate((long) pos.getZ()));
        view.removeAllBlockComponents(blockIndex);
    }

    private MachineUpgradeAsset resolveUpgradeAsset() {
        String baseId = cableType == CableType.ENERGY
                ? HyProTechIds.BLOCK_ENERGY_CABLE
                : HyProTechIds.BLOCK_ITEM_CABLE;
        MachineUpgradeAsset asset = MachineUpgradeAsset.findByBaseBlockId(baseId);
        if (asset != null) {
            return asset;
        }
        if (targetPos != null && playerRef.getReference() != null) {
            Store<EntityStore> store = playerRef.getReference().getStore();
            World world = getWorld(store);
            if (world != null) {
                long chunkIndex = ChunkUtil.indexChunkFromBlock(targetPos.getX(), targetPos.getZ());
                BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
                if (accessor != null) {
                    BlockType blockType = accessor.getBlockType(targetPos.getX(), targetPos.getY(), targetPos.getZ());
                    if (blockType != null && blockType.getId() != null) {
                        return MachineUpgradeAsset.findForBlockId(blockType.getId());
                    }
                }
            }
        }
        return null;
    }

    /** Collects energy cables and accepts contributions until the lowest tier can be upgraded. */
    private void handleEnergyUpgrade(
            Ref<EntityStore> playerRef,
            Store<EntityStore> store,
            World world) {
        MachineUpgradeAsset asset = resolveUpgradeAsset();
        if (asset == null) {
            sendPlayerMessage(playerRef, store, "Energy cable upgrade asset not found.");
            return;
        }

        EnergyNetworkSnapshot snapshot = collectEnergyNetwork(world, asset);
        if (snapshot == null) {
            sendPlayerMessage(playerRef, store, "No cable network found.");
            return;
        }

        int currentTier = snapshot.minTier;
        int nextTier = currentTier + 1;
        if (!asset.canUpgradeTo(nextTier)) {
            sendPlayerMessage(playerRef, store, "Cable network is already at max tier.");
            return;
        }

        ItemContainer inventory = getPlayerInventory(store);
        if (inventory == null) {
            return;
        }

        // Charge for cables at the lowest tier; higher-tier cables are already ahead.
        int upgradeCount = snapshot.minTierCount > 0 ? snapshot.minTierCount : snapshot.cableCount;
        List<MachineUpgradeAsset.ItemAmount> requirements = asset.getUpgradeRequirements(nextTier, upgradeCount);
        Vector3i anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
        UpgradeProgress progress = getUpgradeProgress(world, CableType.ENERGY, anchor, currentTier, true);

        if (isUpgradeComplete(requirements, progress)) {
            int swapped = completeEnergyUpgrade(world, snapshot, asset, currentTier);
            if (swapped > 0) {
                clearUpgradeProgress(world, CableType.ENERGY, anchor);
                sendPlayerMessage(
                        playerRef,
                        store,
                        "Upgraded cable network to " + formatTierLabel(nextTier) + ".");
                refreshAndSend(store, world);
            } else {
                sendPlayerMessage(playerRef, store, "Failed to upgrade cable segments.");
                refreshAndSend(store, world);
            }
            return;
        }

        int taken = depositUpgradeItems(inventory, requirements, progress);
        if (taken <= 0) {
            if (progress != null && progress.hasAnyPaid()) {
                sendPlayerMessage(playerRef, store, buildProgressMessage(requirements, progress));
            } else {
                sendPlayerMessage(playerRef, store, "Missing upgrade materials.");
            }
            refreshAndSend(store, world);
            return;
        }

        if (isUpgradeComplete(requirements, progress)) {
            int swapped = completeEnergyUpgrade(world, snapshot, asset, currentTier);
            if (swapped > 0) {
                clearUpgradeProgress(world, CableType.ENERGY, anchor);
                sendPlayerMessage(
                        playerRef,
                        store,
                        "Upgraded cable network to " + formatTierLabel(nextTier) + ".");
                refreshAndSend(store, world);
                return;
            } else {
                sendPlayerMessage(playerRef, store, "Failed to upgrade cable segments.");
            }
        } else {
            sendPlayerMessage(playerRef, store, buildProgressMessage(requirements, progress));
        }
        refreshAndSend(store, world);
    }

    /** Collects item cables and accepts contributions until the lowest tier can be upgraded. */
    private void handleItemUpgrade(
            Ref<EntityStore> playerRef,
            Store<EntityStore> store,
            World world) {
        MachineUpgradeAsset asset = resolveUpgradeAsset();
        if (asset == null) {
            sendPlayerMessage(playerRef, store, "Item cable upgrade asset not found.");
            return;
        }

        ItemNetworkSnapshot snapshot = collectItemNetwork(world, asset);
        if (snapshot == null) {
            sendPlayerMessage(playerRef, store, "No cable network found.");
            return;
        }

        int currentTier = snapshot.minTier;
        int nextTier = currentTier + 1;
        if (!asset.canUpgradeTo(nextTier)) {
            sendPlayerMessage(playerRef, store, "Cable network is already at max tier.");
            return;
        }

        ItemContainer inventory = getPlayerInventory(store);
        if (inventory == null) {
            return;
        }

        int upgradeCount = snapshot.minTierCount > 0 ? snapshot.minTierCount : snapshot.cableCount;
        List<MachineUpgradeAsset.ItemAmount> requirements = asset.getUpgradeRequirements(nextTier, upgradeCount);
        Vector3i anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
        UpgradeProgress progress = getUpgradeProgress(world, CableType.ITEM, anchor, currentTier, true);

        if (isUpgradeComplete(requirements, progress)) {
            int swapped = completeItemUpgrade(world, snapshot, asset, currentTier);
            if (swapped > 0) {
                clearUpgradeProgress(world, CableType.ITEM, anchor);
                sendPlayerMessage(
                        playerRef,
                        store,
                        "Upgraded cable network to " + formatTierLabel(nextTier) + ".");
                refreshAndSend(store, world);
            } else {
                sendPlayerMessage(playerRef, store, "Failed to upgrade cable segments.");
                refreshAndSend(store, world);
            }
            return;
        }

        int taken = depositUpgradeItems(inventory, requirements, progress);
        if (taken <= 0) {
            if (progress != null && progress.hasAnyPaid()) {
                sendPlayerMessage(playerRef, store, buildProgressMessage(requirements, progress));
            } else {
                sendPlayerMessage(playerRef, store, "Missing upgrade materials.");
            }
            refreshAndSend(store, world);
            return;
        }

        if (isUpgradeComplete(requirements, progress)) {
            int swapped = completeItemUpgrade(world, snapshot, asset, currentTier);
            if (swapped > 0) {
                clearUpgradeProgress(world, CableType.ITEM, anchor);
                sendPlayerMessage(
                        playerRef,
                        store,
                        "Upgraded cable network to " + formatTierLabel(nextTier) + ".");
                refreshAndSend(store, world);
                return;
            } else {
                sendPlayerMessage(playerRef, store, "Failed to upgrade cable segments.");
            }
        } else {
            sendPlayerMessage(playerRef, store, buildProgressMessage(requirements, progress));
        }
        refreshAndSend(store, world);
    }

    /** Rebuilds the network display after a contribution or completed upgrade. */
    private void refreshAndSend(Store<EntityStore> store, World world) {
        UICommandBuilder update = new UICommandBuilder();
        ItemContainer inventory = getPlayerInventory(store);
        refresh(update, world, inventory);
        sendUpdate(update);
    }

    /** Chooses the appropriate network snapshot and fills its statistics and upgrade panel. */
    private void refresh(UICommandBuilder update, World world, ItemContainer inventory) {
        if (world == null || targetPos == null) {
            showNoNetwork(update);
            return;
        }

        MachineUpgradeAsset asset = resolveUpgradeAsset();
        if (cableType == CableType.ENERGY) {
            EnergyNetworkSnapshot snapshot = collectEnergyNetwork(world, asset);
            if (snapshot == null) {
                showNoNetwork(update);
                return;
            }
            update.set("#CableNetworkType.Text", "Energy Cable Network");
            update.set("#CableNetworkSize.Text", "Cables: " + snapshot.cableCount);
            update.set("#CableNetworkStats.Text", buildEnergyStats(snapshot));
            update.set("#PickupNetworkButton.Text", confirmPickupArmed ? "Confirm Pickup" : "Pick Up Network");
            Vector3i anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
            UpgradeProgress progress = getUpgradeProgress(world, CableType.ENERGY, anchor, snapshot.minTier, false);
            int upgradeCount = snapshot.minTierCount > 0 ? snapshot.minTierCount : snapshot.cableCount;
            updateUpgradePanel(update, asset, snapshot.minTier, snapshot.maxTier, upgradeCount, inventory, true, progress);
        } else {
            ItemNetworkSnapshot snapshot = collectItemNetwork(world, asset);
            if (snapshot == null) {
                showNoNetwork(update);
                return;
            }
            update.set("#CableNetworkType.Text", "Item Cable Network");
            update.set("#CableNetworkSize.Text", "Cables: " + snapshot.cableCount);
            update.set("#CableNetworkStats.Text", buildItemStats(snapshot));
            update.set("#PickupNetworkButton.Text", confirmPickupArmed ? "Confirm Pickup" : "Pick Up Network");
            Vector3i anchor = snapshot.anchor != null ? snapshot.anchor : targetPos;
            UpgradeProgress progress = getUpgradeProgress(world, CableType.ITEM, anchor, snapshot.minTier, false);
            int upgradeCount = snapshot.minTierCount > 0 ? snapshot.minTierCount : snapshot.cableCount;
            updateUpgradePanel(update, asset, snapshot.minTier, snapshot.maxTier, upgradeCount, inventory, false, progress);
        }
    }

    public void update(World world, Store<EntityStore> store) {
        refreshAndSend(store, world);
    }

    /** Clears network details and requirement rows when no network is found. */
    private void showNoNetwork(UICommandBuilder update) {
        update.set("#CableNetworkType.Text", "Cable Network");
        update.set("#CableNetworkSize.Text", "Cables: 0");
        update.set("#CableNetworkStats.Text", "");
        update.set("#UpgradeTier.Text", "Tier: -");
        update.set("#UpgradeNextTier.Text", "Next: -");
        update.set("#UpgradeStats.Text", "");
        update.set("#UpgradeButton.Text", "No Network");
        update.set("#PickupNetworkButton.Text", "No Network");
        update.set("#UpgradeReqEmpty.Text", "No cable network found.");
        update.set("#UpgradeReqEmpty.Visible", true);
        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", false);
            update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
            update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
            update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
        }
    }

    /** Shows the tier range, next-tier statistics and paid or available upgrade materials. */
    private void updateUpgradePanel(
            UICommandBuilder update,
            MachineUpgradeAsset asset,
            int minTier,
            int maxTier,
            int upgradeCount,
            ItemContainer inventory,
            boolean energyCable,
            UpgradeProgress progress) {
        String tierLabel = minTier == maxTier
                ? formatTierLabel(minTier)
                : "Mixed (" + formatTierLabel(minTier) + "-" + formatTierLabel(maxTier) + ")";
        update.set("#UpgradeTier.Text", "Tier: " + tierLabel);

        int nextTier = minTier + 1;
        boolean hasNextTier = asset != null && asset.canUpgradeTo(nextTier);
        String nextText = hasNextTier
                ? "Next: " + formatTierLabel(nextTier)
                : "Next: Max";
        update.set("#UpgradeNextTier.Text", nextText);

        update.set("#UpgradeStats.Text", buildUpgradeStatsText(asset, nextTier, hasNextTier, energyCable));

        List<MachineUpgradeAsset.ItemAmount> requirements =
                hasNextTier ? asset.getUpgradeRequirements(nextTier, upgradeCount) : List.of();
        boolean readyToUpgrade = hasNextTier;
        boolean hasDepositItems = false;
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            int required = requirement.getQuantity();
            int paidAmount = progress == null ? 0 : progress.getPaid(requirement.getItemId());
            if (paidAmount < required) {
                readyToUpgrade = false;
            }
            int available = inventory == null ? 0 : countItem(inventory, requirement.getItemId());
            if (paidAmount < required && available > 0) {
                hasDepositItems = true;
            }
        }

        String buttonText;
        if (!hasNextTier) {
            buttonText = "Max Tier";
        } else if (readyToUpgrade) {
            buttonText = "Upgrade";
        } else {
            buttonText = hasDepositItems ? "Deposit" : "Missing Items";
        }
        update.set("#UpgradeButton.Text", buttonText);

        update.set("#UpgradeReqEmpty.Text", "No further upgrades.");
        update.set("#UpgradeReqEmpty.Visible", !hasNextTier);
        for (int i = 0; i < UPGRADE_ROW_IDS.length; i++) {
            boolean visible = hasNextTier && i < requirements.size();
            update.set(UPGRADE_ROW_IDS[i] + ".Visible", visible);
            if (visible) {
                MachineUpgradeAsset.ItemAmount requirement = requirements.get(i);
                int required = requirement.getQuantity();
                int paidAmount = progress == null ? 0 : progress.getPaid(requirement.getItemId());
                int paid = Math.min(paidAmount, Math.max(0, required));
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", UiItemIds.safeItemId(requirement.getItemId()));
                update.set(UPGRADE_NAME_IDS[i] + ".Text", UiItemIds.resolveItemDisplayName(requirement.getItemId()));
                update.set(UPGRADE_QTY_IDS[i] + ".Text", paid + "/" + required);
            } else {
                update.set(UPGRADE_SLOT_IDS[i] + ".ItemId", "");
                update.set(UPGRADE_NAME_IDS[i] + ".Text", "");
                update.set(UPGRADE_QTY_IDS[i] + ".Text", "");
            }
        }
    }

    /** Raises lower-tier energy cables, updates their limits and queues their block swaps. */
    private int completeEnergyUpgrade(
            World world,
            EnergyNetworkSnapshot snapshot,
            MachineUpgradeAsset asset,
            int currentTier) {
        if (world == null || snapshot == null) {
            return 0;
        }
        int swapped = 0;
        for (EnergyCableEntry cable : snapshot.cables) {
            if (cable.tier != currentTier || cable.position == null) {
                continue;
            }
            MachineUpgradeAsset.TransitionPlan plan = asset != null
                    ? asset.planUpgradeFromTier(cable.tier, 1)
                    : MachineUpgradeAsset.planUpgrade(world, cable.position, 1);
            if (plan != null && UpgradePersistence.executeTierTransition(world, cable.position, plan)) {
                swapped++;
            }
        }
        return swapped;
    }

    /** Raises lower-tier item cables, updates their limits and queues their block swaps. */
    private int completeItemUpgrade(
            World world,
            ItemNetworkSnapshot snapshot,
            MachineUpgradeAsset asset,
            int currentTier) {
        if (world == null || snapshot == null) {
            return 0;
        }
        int swapped = 0;
        for (ItemCableEntry cable : snapshot.cables) {
            if (cable.tier != currentTier || cable.position == null) {
                continue;
            }
            MachineUpgradeAsset.TransitionPlan plan = asset != null
                    ? asset.planUpgradeFromTier(cable.tier, 1)
                    : MachineUpgradeAsset.planUpgrade(world, cable.position, 1);
            if (plan != null && UpgradePersistence.executeTierTransition(world, cable.position, plan)) {
                swapped++;
            }
        }
        return swapped;
    }

    /** Checks whether contributions cover every positive requirement. */
    private boolean isUpgradeComplete(
            List<MachineUpgradeAsset.ItemAmount> requirements,
            UpgradeProgress progress) {
        if (requirements == null || requirements.isEmpty()) {
            return true;
        }
        if (progress == null) {
            return false;
        }
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            int required = requirement.getQuantity();
            if (required <= 0) {
                continue;
            }
            if (progress.getPaid(requirement.getItemId()) < required) {
                return false;
            }
        }
        return true;
    }

    private int depositUpgradeItems(
            ItemContainer inventory,
            List<MachineUpgradeAsset.ItemAmount> requirements,
            UpgradeProgress progress) {
        if (inventory == null || requirements == null || requirements.isEmpty() || progress == null) {
            return 0;
        }
        int totalTaken = 0;
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            String itemId = requirement.getItemId();
            int required = requirement.getQuantity();
            if (required <= 0 || itemId == null || itemId.isEmpty()) {
                continue;
            }
            int paid = progress.getPaid(itemId);
            int remaining = required - paid;
            if (remaining <= 0) {
                continue;
            }
            int available = countItem(inventory, itemId);
            int toTake = Math.min(remaining, available);
            if (toTake <= 0) {
                continue;
            }
            String actualItemId = resolveMatchingInventoryItemId(inventory, itemId);
            List<ItemStack> stacks = new ArrayList<>(1);
            stacks.add(new ItemStack(actualItemId, toTake));
            ListTransaction<ItemStackTransaction> transaction = inventory.removeItemStacks(stacks);
            if (transaction == null || !transaction.succeeded()) {
                continue;
            }
            progress.addPaid(itemId, toTake);
            totalTaken += toTake;
        }
        return totalTaken;
    }

    private String resolveMatchingInventoryItemId(ItemContainer container, String targetItemId) {
        if (container == null || targetItemId == null) {
            return targetItemId;
        }
        short capacity = container.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            String stackId = stack.getItemId();
            if (stackId != null && targetItemId.equalsIgnoreCase(stackId)) {
                return stackId;
            }
        }
        return targetItemId;
    }

    /** Formats contributed and required quantities for each upgrade material. */
    private String buildProgressMessage(
            List<MachineUpgradeAsset.ItemAmount> requirements,
            UpgradeProgress progress) {
        if (requirements == null || requirements.isEmpty() || progress == null) {
            return "Upgrade progress updated.";
        }
        StringBuilder text = new StringBuilder("Upgrade progress: ");
        boolean first = true;
        for (MachineUpgradeAsset.ItemAmount requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            String itemId = requirement.getItemId();
            int required = requirement.getQuantity();
            if (required <= 0 || itemId == null || itemId.isEmpty()) {
                continue;
            }
            if (!first) {
                text.append(", ");
            }
            int paid = Math.min(progress.getPaid(itemId), Math.max(0, required));
            text.append(formatRequirementName(itemId))
                    .append(' ')
                    .append(paid)
                    .append('/')
                    .append(required);
            first = false;
        }
        return text.toString();
    }

    /** Looks up or creates contribution progress, resetting it when the network tier changes. */
    private static UpgradeProgress getUpgradeProgress(
            World world,
            CableType type,
            Vector3i anchor,
            int tier,
            boolean create) {
        if (world == null || type == null || anchor == null) {
            return null;
        }
        UpgradeKey key = new UpgradeKey(type, anchor);
        synchronized (UPGRADE_QUEUE) {
            Map<UpgradeKey, UpgradeProgress> byKey = UPGRADE_QUEUE.get(world);
            if (byKey == null) {
                if (!create) {
                    return null;
                }
                byKey = new HashMap<>();
                UPGRADE_QUEUE.put(world, byKey);
            }
            UpgradeProgress progress = byKey.get(key);
            if (progress == null) {
                if (!create) {
                    return null;
                }
                progress = new UpgradeProgress(tier);
                byKey.put(key, progress);
                return progress;
            }
            if (progress.tier != tier) {
                progress.reset(tier);
            }
            return progress;
        }
    }

    /** Removes the contribution record after its upgrade completes. */
    private static void clearUpgradeProgress(World world, CableType type, Vector3i anchor) {
        if (world == null || type == null || anchor == null) {
            return;
        }
        UpgradeKey key = new UpgradeKey(type, anchor);
        synchronized (UPGRADE_QUEUE) {
            Map<UpgradeKey, UpgradeProgress> byKey = UPGRADE_QUEUE.get(world);
            if (byKey == null) {
                return;
            }
            byKey.remove(key);
            if (byKey.isEmpty()) {
                UPGRADE_QUEUE.remove(world);
            }
        }
    }

    /** Chooses the lexicographically smallest cable position as a stable network key. */
    private static Vector3i selectAnchor(Vector3i current, Vector3i candidate) {
        if (candidate == null) {
            return current;
        }
        if (current == null) {
            return candidate;
        }
        if (candidate.getX() < current.getX()) {
            return candidate;
        }
        if (candidate.getX() > current.getX()) {
            return current;
        }
        if (candidate.getY() < current.getY()) {
            return candidate;
        }
        if (candidate.getY() > current.getY()) {
            return current;
        }
        if (candidate.getZ() < current.getZ()) {
            return candidate;
        }
        return current;
    }

    /** Formats the network's total stored energy, capacity and limiting transfer rate. */
    private String buildEnergyStats(EnergyNetworkSnapshot snapshot) {
        if (snapshot == null) {
            return "";
        }
        int maxTransfer = snapshot.maxTransfer == Integer.MAX_VALUE ? 0 : snapshot.maxTransfer;
        return "Stored: " + EnergyUnits.formatEnergyWithCapacity(snapshot.totalEnergy, snapshot.totalCapacity)
                + " | Max: " + maxTransfer + " J/s";
    }

    /** Formats the item network's limiting transfer rate. */
    private String buildItemStats(ItemNetworkSnapshot snapshot) {
        if (snapshot == null) {
            return "";
        }
        int maxTransfer = snapshot.maxTransfer == Integer.MAX_VALUE ? 0 : snapshot.maxTransfer;
        return "Max Transfer: " + maxTransfer + " items/s";
    }

    private static Holder<ChunkStore> resolveTierPrototype(MachineUpgradeAsset asset, int tier) {
        if (asset == null || tier < 0) {
            return null;
        }
        String blockId = asset.resolveBlockIdForTier(tier);
        if (blockId == null || blockId.isEmpty()) {
            return null;
        }
        int blockIndex = BlockType.getAssetMap().getIndex(blockId);
        if (blockIndex == Integer.MIN_VALUE) {
            return null;
        }
        BlockType blockType = BlockType.getAssetMap().getAsset(blockIndex);
        return blockType == null ? null : blockType.getBlockEntity();
    }

    /** Describes the next energy or item cable tier, or reports the maximum tier. */
    private String buildUpgradeStatsText(
            MachineUpgradeAsset asset,
            int nextTier,
            boolean hasNextTier,
            boolean energyCable) {
        if (!hasNextTier || asset == null) {
            return "Max tier reached.";
        }
        Holder<ChunkStore> protoHolder = resolveTierPrototype(asset, nextTier);

        if (energyCable) {
            int capacity = 0;
            int maxTransfer = 0;
            if (protoHolder != null && HyProTechComponents.ENERGY != null) {
                EnergyNodeComponent protoEnergy = protoHolder.getComponent(HyProTechComponents.ENERGY);
                if (protoEnergy != null) {
                    capacity = protoEnergy.getCapacity();
                    maxTransfer = protoEnergy.getMaxTransfer();
                }
            }
            return "Next capacity: " + capacity + " each | Max: " + maxTransfer + " J/s";
        }

        int maxTransfer = 0;
        if (protoHolder != null && HyProTechComponents.ITEM != null) {
            ItemNodeComponent protoItem = protoHolder.getComponent(HyProTechComponents.ITEM);
            if (protoItem != null) {
                maxTransfer = protoItem.getMaxTransfer();
            }
        }
        return "Next max transfer: " + maxTransfer + " items/s";
    }

    private static String formatTierLabel(int tier) {
        return tier <= 0 ? "Basic" : "Tier " + tier;
    }

    private int resolveCableTier(World world, int x, int y, int z, MachineUpgradeAsset asset, int fallbackTier) {
        if (asset != null && world != null) {
            long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
            BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
            if (accessor != null) {
                BlockType blockType = accessor.getBlockType(x, y, z);
                if (blockType != null && blockType.getId() != null) {
                    int parsed = asset.resolveTierFromBlockId(blockType.getId());
                    if (parsed >= 0) {
                        return parsed;
                    }
                }
            }
        }
        return Math.max(0, fallbackTier);
    }

    /** Traverses connected same-color energy cables using their enabled side connections. */
    private EnergyNetworkSnapshot collectEnergyNetwork(World world, MachineUpgradeAsset asset) {
        if (world == null || HyProTechComponents.ENERGY == null) {
            return null;
        }

        EnergyNetworkSnapshot snapshot = new EnergyNetworkSnapshot();
        Deque<Vector3i> queue = new ArrayDeque<>();
        Long2ObjectMap<IntOpenHashSet> visited = new Long2ObjectOpenHashMap<>();

        if (!markVisited(visited, targetPos.getX(), targetPos.getY(), targetPos.getZ())) {
            return null;
        }
        queue.add(targetPos);

        // Traverse each discovered cable once, collecting its tier and transfer statistics.
        while (!queue.isEmpty()) {
            Vector3i pos = queue.removeFirst();
            EnergyNodeComponent node =
                    BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.ENERGY);
            if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.CABLE) {
                continue;
            }

            // The first cable establishes the color shared by the energy network.
            if (snapshot.cableCount == 0) {
                snapshot.cableColor = node.getCableColor();
            } else if (node.getCableColor() != snapshot.cableColor) {
                continue;
            }

            int tier = resolveCableTier(world, pos.getX(), pos.getY(), pos.getZ(), asset, node.getCableTier());
            snapshot.addCable(node, new Vector3i(pos.getX(), pos.getY(), pos.getZ()), tier);

            for (EnergySide side : EnergySide.VALUES) {
                if (!canCableConnect(node, side)) {
                    continue;
                }
                int nx = pos.getX() + side.dx();
                int ny = pos.getY() + side.dy();
                int nz = pos.getZ() + side.dz();
                if (ny < ChunkUtil.MIN_Y || ny >= ChunkUtil.HEIGHT) {
                    continue;
                }
                if (!markVisited(visited, nx, ny, nz)) {
                    continue;
                }

                EnergyNodeComponent neighbor =
                        BlockComponentCompat.get(world, nx, ny, nz, HyProTechComponents.ENERGY);
                EnergySide neighborSide = side.opposite();
                if (neighbor != null
                        && neighbor.getNodeType() == EnergyNodeComponent.NodeType.CABLE
                        && neighbor.getCableColor() == snapshot.cableColor
                        && canCableConnect(neighbor, neighborSide)) {
                    queue.add(new Vector3i(nx, ny, nz));
                }
            }
        }

        return snapshot.cableCount > 0 ? snapshot : null;
    }

    /** Traverses adjacent item cable components to build the upgrade snapshot. */
    private ItemNetworkSnapshot collectItemNetwork(World world, MachineUpgradeAsset asset) {
        if (world == null || HyProTechComponents.ITEM == null) {
            return null;
        }

        ItemNetworkSnapshot snapshot = new ItemNetworkSnapshot();
        Deque<Vector3i> queue = new ArrayDeque<>();
        Long2ObjectMap<IntOpenHashSet> visited = new Long2ObjectOpenHashMap<>();

        if (!markVisited(visited, targetPos.getX(), targetPos.getY(), targetPos.getZ())) {
            return null;
        }
        queue.add(targetPos);

        while (!queue.isEmpty()) {
            Vector3i pos = queue.removeFirst();
            ItemNodeComponent node =
                    BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), HyProTechComponents.ITEM);
            if (node == null) {
                continue;
            }

            int tier = resolveCableTier(world, pos.getX(), pos.getY(), pos.getZ(), asset, node.getCableTier());
            snapshot.addCable(node, new Vector3i(pos.getX(), pos.getY(), pos.getZ()), tier);

            for (EnergySide side : EnergySide.VALUES) {
                int nx = pos.getX() + side.dx();
                int ny = pos.getY() + side.dy();
                int nz = pos.getZ() + side.dz();
                if (ny < ChunkUtil.MIN_Y || ny >= ChunkUtil.HEIGHT) {
                    continue;
                }
                if (!markVisited(visited, nx, ny, nz)) {
                    continue;
                }
                ItemNodeComponent neighbor =
                        BlockComponentCompat.get(world, nx, ny, nz, HyProTechComponents.ITEM);
                if (neighbor != null) {
                    queue.add(new Vector3i(nx, ny, nz));
                }
            }
        }

        return snapshot.cableCount > 0 ? snapshot : null;
    }

    /** Accepts a cable side that allows either input or output. */
    private boolean canCableConnect(EnergyNodeComponent node, EnergySide side) {
        return node.allowsInput(side) || node.allowsOutput(side);
    }

    /** Marks a chunk-local block index to prevent repeated visits during traversal. */
    private boolean markVisited(Long2ObjectMap<IntOpenHashSet> visited, int x, int y, int z) {
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        int localX = ChunkUtil.localCoordinate((long) x);
        int localZ = ChunkUtil.localCoordinate((long) z);
        int blockIndex = ChunkCompat.indexBlockInColumn(localX, y, localZ);

        IntOpenHashSet set = visited.get(chunkIndex);
        if (set == null) {
            set = new IntOpenHashSet();
            visited.put(chunkIndex, set);
        }
        return set.add(blockIndex);
    }

    private ItemContainer getPlayerInventory(Store<EntityStore> store) {
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null) {
            return null;
        }
        Player player = store.getComponent(playerEntityRef, Player.getComponentType());
        if (player == null) {
            return null;
        }
        Inventory inventory = player.getInventory();
        return inventory == null ? null : inventory.getStorage();
    }

    /** Totals the matching item quantity across the container's slots. */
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
            String stackItemId = stack.getItemId();
            if (stackItemId != null && itemId.equalsIgnoreCase(stackItemId)) {
                total += stack.getQuantity();
            }
        }
        return total;
    }

    /** Converts an ingredient ID to a readable requirement label. */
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

    /** Reports upgrade progress or errors to an available player. */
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
        EntityStore entityStore = store.getExternalData();
        return entityStore == null ? null : entityStore.getWorld();
    }

    private static final class CableBlockEntry {
        private final Vector3i position;
        private final int tier;

        private CableBlockEntry(Vector3i position, int tier) {
            this.position = position;
            this.tier = tier;
        }
    }

    /** Energy-cable entries and aggregate values captured during traversal. */
    private static final class EnergyNetworkSnapshot {
        private final List<EnergyCableEntry> cables = new ArrayList<>();
        private Vector3i anchor;
        private int cableCount;
        private int minTierCount;
        private int totalEnergy;
        private int totalCapacity;
        private int maxTransfer = Integer.MAX_VALUE;
        private int cableColor;
        private int minTier = Integer.MAX_VALUE;
        private int maxTier = Integer.MIN_VALUE;

        /** Adds an energy cable and updates totals, tier range, anchor and transfer limit. */
        private void addCable(EnergyNodeComponent node, Vector3i position, int tier) {
            cables.add(new EnergyCableEntry(node, position, tier));
            anchor = selectAnchor(anchor, position);
            cableCount++;
            totalEnergy += node.getEnergy();
            totalCapacity += node.getCapacity();
            maxTransfer = Math.min(maxTransfer, node.getMaxTransfer());
            if (tier < minTier) {
                minTier = tier;
                minTierCount = 1;
            } else if (tier == minTier) {
                minTierCount++;
            }
            maxTier = Math.max(maxTier, tier);
        }

        private void applySimulatedUpgrade(MachineUpgradeAsset asset, int targetTier) {
            int oldMinTier = minTier;
            Holder<ChunkStore> protoHolder = resolveTierPrototype(asset, targetTier);
            EnergyNodeComponent protoEnergy = (protoHolder != null && HyProTechComponents.ENERGY != null)
                    ? protoHolder.getComponent(HyProTechComponents.ENERGY)
                    : null;

            totalCapacity = 0;
            maxTransfer = Integer.MAX_VALUE;
            minTier = Integer.MAX_VALUE;
            maxTier = Integer.MIN_VALUE;
            minTierCount = 0;

            for (EnergyCableEntry cable : cables) {
                int newTier = cable.tier == oldMinTier ? targetTier : cable.tier;
                int cap = cable.node.getCapacity();
                int transfer = cable.node.getMaxTransfer();
                if (cable.tier == oldMinTier && protoEnergy != null) {
                    if (protoEnergy.getCapacity() > 0) {
                        cap = protoEnergy.getCapacity();
                    }
                    if (protoEnergy.getMaxTransfer() > 0) {
                        transfer = protoEnergy.getMaxTransfer();
                    }
                }
                totalCapacity += cap;
                maxTransfer = Math.min(maxTransfer, transfer);
                if (newTier < minTier) {
                    minTier = newTier;
                    minTierCount = 1;
                } else if (newTier == minTier) {
                    minTierCount++;
                }
                maxTier = Math.max(maxTier, newTier);
            }
        }
    }

    /** An energy cable and the chunk data needed to save and replace it. */
    private static final class EnergyCableEntry {
        private final EnergyNodeComponent node;
        private final Vector3i position;
        private final int tier;

        private EnergyCableEntry(EnergyNodeComponent node, Vector3i position, int tier) {
            this.node = node;
            this.position = position;
            this.tier = tier;
        }
    }

    /** Item-cable entries and aggregate values captured during traversal. */
    private static final class ItemNetworkSnapshot {
        private final List<ItemCableEntry> cables = new ArrayList<>();
        private Vector3i anchor;
        private int cableCount;
        private int minTierCount;
        private int maxTransfer = Integer.MAX_VALUE;
        private int minTier = Integer.MAX_VALUE;
        private int maxTier = Integer.MIN_VALUE;

        /** Adds an item cable and updates its tier range, anchor and transfer limit. */
        private void addCable(ItemNodeComponent node, Vector3i position, int tier) {
            cables.add(new ItemCableEntry(node, position, tier));
            anchor = selectAnchor(anchor, position);
            cableCount++;
            maxTransfer = Math.min(maxTransfer, node.getMaxTransfer());
            if (tier < minTier) {
                minTier = tier;
                minTierCount = 1;
            } else if (tier == minTier) {
                minTierCount++;
            }
            maxTier = Math.max(maxTier, tier);
        }

        private void applySimulatedUpgrade(MachineUpgradeAsset asset, int targetTier) {
            int oldMinTier = minTier;
            Holder<ChunkStore> protoHolder = resolveTierPrototype(asset, targetTier);
            ItemNodeComponent protoItem = (protoHolder != null && HyProTechComponents.ITEM != null)
                    ? protoHolder.getComponent(HyProTechComponents.ITEM)
                    : null;

            maxTransfer = Integer.MAX_VALUE;
            minTier = Integer.MAX_VALUE;
            maxTier = Integer.MIN_VALUE;
            minTierCount = 0;

            for (ItemCableEntry cable : cables) {
                int newTier = cable.tier == oldMinTier ? targetTier : cable.tier;
                int transfer = cable.node.getMaxTransfer();
                if (cable.tier == oldMinTier && protoItem != null && protoItem.getMaxTransfer() > 0) {
                    transfer = protoItem.getMaxTransfer();
                }
                maxTransfer = Math.min(maxTransfer, transfer);
                if (newTier < minTier) {
                    minTier = newTier;
                    minTierCount = 1;
                } else if (newTier == minTier) {
                    minTierCount++;
                }
                maxTier = Math.max(maxTier, newTier);
            }
        }
    }

    /** An item cable and the chunk data needed to save and replace it. */
    private static final class ItemCableEntry {
        private final ItemNodeComponent node;
        private final Vector3i position;
        private final int tier;

        private ItemCableEntry(ItemNodeComponent node, Vector3i position, int tier) {
            this.node = node;
            this.position = position;
            this.tier = tier;
        }
    }

    /** Identifies a contribution record by cable type and network anchor. */
    private static final class UpgradeKey {
        private final CableType type;
        private final int x;
        private final int y;
        private final int z;

        private UpgradeKey(CableType type, Vector3i anchor) {
            this.type = type;
            this.x = anchor.getX();
            this.y = anchor.getY();
            this.z = anchor.getZ();
        }

        /** Keys match when cable type and all anchor coordinates match. */
        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof UpgradeKey)) {
                return false;
            }
            UpgradeKey other = (UpgradeKey) obj;
            return x == other.x
                    && y == other.y
                    && z == other.z
                    && type == other.type;
        }

        /** Combines the cable type and anchor coordinates into a hash. */
        @Override
        public int hashCode() {
            int result = type == null ? 0 : type.hashCode();
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + z;
            return result;
        }
    }

    /** Tracks contributed item quantities for one network tier in memory. */
    private static final class UpgradeProgress {
        private int tier;
        private final Map<String, Integer> paid = new HashMap<>();

        private UpgradeProgress(int tier) {
            this.tier = tier;
        }

        private static String normalizeKey(String itemId) {
            return itemId.toLowerCase(Locale.ROOT);
        }

        /** Returns the contributed quantity for an item, defaulting to zero. */
        private int getPaid(String itemId) {
            if (itemId == null || itemId.isEmpty()) {
                return 0;
            }
            Integer value = paid.get(normalizeKey(itemId));
            return value == null ? 0 : value;
        }

        /** Credits a positive contribution for a nonempty item ID. */
        private void addPaid(String itemId, int amount) {
            if (itemId == null || itemId.isEmpty() || amount <= 0) {
                return;
            }
            String key = normalizeKey(itemId);
            int current = getPaid(itemId);
            paid.put(key, current + amount);
        }

        /** Starts tracking a new tier and clears contributions from the previous tier. */
        private void reset(int newTier) {
            tier = newTier;
            paid.clear();
        }

        /** Reports whether any material contribution has been recorded. */
        private boolean hasAnyPaid() {
            return !paid.isEmpty();
        }
    }
}
