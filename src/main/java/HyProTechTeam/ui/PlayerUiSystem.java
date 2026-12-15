package HyProTechTeam.ui;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergySide;
import HyProTechTeam.energy.EnergyUnits;
import HyProTechTeam.energy.SunlightUtil;
import HyProTechTeam.energy.WindUtil;
import HyProTechTeam.item.ItemNodeComponent;
import HyProTechTeam.machine.AreaMachineComponent;
import HyProTechTeam.machine.MachineComponent;
import com.hypixel.hytale.builtin.crafting.window.ProcessingBenchWindow;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.protocol.BlockPosition;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageEvent;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageEventType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.entity.entities.player.hud.HudManager;
import com.hypixel.hytale.server.core.entity.entities.player.pages.CustomUIPage;
import com.hypixel.hytale.server.core.entity.entities.player.windows.Window;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.EventTitleUtil;
import com.hypixel.hytale.server.core.util.TargetUtil;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.hypixel.hytale.logger.HytaleLogger;
import java.util.logging.Level;


/** Refreshes player-facing block information, machine pages and the optional furnace HUD. */
public class PlayerUiSystem extends EntityTickingSystem<EntityStore> {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    private static final double LOOK_DISTANCE = 6.0;
    private static final long SOLAR_UPDATE_INTERVAL_MS = 1000L;
    private static final long FURNACE_UPDATE_INTERVAL_MS = 100L;
    private static final long FURNACE_WINDOW_GRACE_MS = 0L;
    private static final long FURNACE_HUD_MIN_OPEN_MS = 1000L;
    private static final long FURNACE_NODE_GRACE_MS = 500L;
    private static final long FURNACE_HUD_SHOW_GRACE_MS = 250L;
    private static final boolean ENABLE_FURNACE_HUD = false;

    private static int tickDelay = 0;

    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;
    private final ComponentType<ChunkStore, ItemNodeComponent> itemType;
    private final ComponentType<ChunkStore, MachineComponent> machineType;
    private final ComponentType<ChunkStore, AreaMachineComponent> areaMachineType;
    private final Map<UUID, DisplayState> displayStates = new HashMap<>();
    private final Map<UUID, FurnaceHudState> furnaceHudStates = new HashMap<>();

    public PlayerUiSystem(
            ComponentType<ChunkStore, EnergyNodeComponent> energyType,
            ComponentType<ChunkStore, ItemNodeComponent> itemType,
            ComponentType<ChunkStore, MachineComponent> machineType,
            ComponentType<ChunkStore, AreaMachineComponent> areaMachineType) {
        this.energyType = energyType;
        this.itemType = itemType;
        this.machineType = machineType;
        this.areaMachineType = areaMachineType;
    }

    /** Runs only for entities carrying a player component. */
    @Override
    public Query<EntityStore> getQuery() {
        return Archetype.of(Player.getComponentType());
    }

    /** Serializes updates because the system keeps mutable state per player. */
    @Override
    public boolean isParallel(int total, int chunkSize) {
        return false;
    }

    /** Resolves the player and world before updating titles, HUD and any open page. */
    @Override
    public void tick(
            float delta,
            int entityIndex,
            ArchetypeChunk<EntityStore> chunk,
            Store<EntityStore> store,
            CommandBuffer<EntityStore> commandBuffer) {
        // Tick delay to save resources for update
        tickDelay++;
        if (tickDelay <= 5) {
            return;
        }
        tickDelay = 0;

        Player player = chunk.getComponent(entityIndex, Player.getComponentType());
        if (player == null) {
            return;
        }

        Ref<EntityStore> entityRef = chunk.getReferenceTo(entityIndex);
        if (entityRef == null || !entityRef.isValid()) {
            return;
        }
        PlayerRef playerRef = store.getComponent(entityRef, PlayerRef.getComponentType());
        if (playerRef == null) {
            return;
        }

        EntityStore entityStore = store.getExternalData();
        World world = entityStore == null ? null : entityStore.getWorld();
        if (world == null) {
            return;
        }

        updateSolarHud(entityRef, playerRef, world, store, commandBuffer);
        updateFurnaceHud(player, playerRef, world);
        updateCustomPage(player, playerRef, store, world);
    }

    /** Displays contextual status for the targeted energy node or item cable. */
    private void updateSolarHud(
            Ref<EntityStore> entityRef,
            PlayerRef playerRef,
            World world,
            Store<EntityStore> store,
            CommandBuffer<EntityStore> commandBuffer) {
        org.joml.Vector3i targetRaw = TargetUtil.getTargetBlock(entityRef, LOOK_DISTANCE, commandBuffer);
        Vector3i target = targetRaw == null ? null : new Vector3i(targetRaw);
        DisplayState state = getDisplayState(playerRef);

        if (target == null) {
            hideTitleIfNeeded(playerRef, state);
            return;
        }

        long chunkIndex = ChunkUtil.indexChunkFromBlock(target.getX(), target.getZ());
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            hideTitleIfNeeded(playerRef, state);
            return;
        }

        EnergyNodeComponent node = getEnergyNodeAt(world, target.getX(), target.getY(), target.getZ());
        ItemNodeComponent itemNode = null;
        Vector3i effectiveTarget = target;
        if (node == null) {
            itemNode = getItemNodeAt(world, target.getX(), target.getY(), target.getZ());
        }
        // A targeted furnace part may have its energy component on the block below.
        if (node == null && itemNode == null && target.getY() > ChunkUtil.MIN_Y) {
            int belowY = target.getY() - 1;
            EnergyNodeComponent belowNode = getEnergyNodeAt(world, target.getX(), belowY, target.getZ());
            if (belowNode != null && belowNode.getNodeType() == EnergyNodeComponent.NodeType.FURNACE) {
                node = belowNode;
                effectiveTarget = new Vector3i(target.getX(), belowY, target.getZ());
            }
        }
        if (node == null && itemNode == null) {
            hideTitleIfNeeded(playerRef, state);
            return;
        }

        // Build a title specific to the targeted node type, including network aggregates for cables.
        String title;
        String subtitle;
        TargetKind targetKind;
        if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.SOLAR) {
            // Solar output accounts for world sunlight and is zero when the sky is blocked.
            double sunlightFactor = 1.0;
            WorldTimeResource timeResource = store.getResource(WorldTimeResource.getResourceType());
            if (timeResource != null) {
                double baseFactor = timeResource.getSunlightFactor();
                sunlightFactor = SunlightUtil.adjustedSunlightFactor(world, timeResource, baseFactor);
            }
            if (!SunlightUtil.hasSkyAccess(world, target.getX(), target.getY(), target.getZ())) {
                sunlightFactor = 0.0;
            }
            int output = (int) Math.round(node.getGeneration() * sunlightFactor);
            int tier = resolveBlockTier(world, target.getX(), target.getY(), target.getZ(), node.getSolarTier());
            title = formatTierName(tier) + " Solar Panel";
            subtitle = "Output: " + EnergyUnits.formatWatts(output);
            targetKind = TargetKind.SOLAR;
        } else if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.WIND) {
            // Wind output uses the factor calculated for the turbine's position.
            double windFactor = WindUtil.getWindFactor(world, target.getX(), target.getY(), target.getZ());
            int output = (int) Math.round(node.getGeneration() * windFactor);
            int tier = resolveBlockTier(world, target.getX(), target.getY(), target.getZ(), node.getWindTier());
            title = formatTierName(tier) + " Wind Turbine";
            subtitle = "Output: " + EnergyUnits.formatWatts(output);
            targetKind = TargetKind.WIND;
        } else if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.CABLE) {
            CableNetworkInfo info = getCableNetworkInfo(world, target);
            if (info == null) {
                hideTitleIfNeeded(playerRef, state);
                return;
            }
            String tierName = info.minTier == info.maxTier
                    ? formatTierName(info.minTier)
                    : "Mixed";
            title = info.cableCount > 1
                    ? tierName + " Cable (" + info.cableCount + "x)"
                    : tierName + " Cable";
            subtitle = "Stored: "
                    + EnergyUnits.formatEnergyWithCapacity(info.totalEnergy, info.totalCapacity)
                    + " | Max: " + info.maxTransfer + " J/s";
            targetKind = TargetKind.CABLE;
        } else if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.BATTERY) {
            title = "Battery";
            subtitle = "Energy: " + EnergyUnits.formatEnergyWithCapacity(node.getEnergy(), node.getCapacity());
            targetKind = TargetKind.BATTERY;
        } else if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.FURNACE) {
            int progressMax = node.getProgressMax();
            int progress = node.getProgress();
            int percent = progressMax > 0 ? (int) Math.round(100.0 * progress / progressMax) : 0;
            title = "Electric Furnace";
            subtitle = "Energy: " + EnergyUnits.formatEnergyWithCapacity(node.getEnergy(), node.getCapacity())
                    + " | Progress: " + percent + "%";
            targetKind = TargetKind.FURNACE;
        } else if (itemNode != null) {
            ItemCableNetworkInfo info = getItemCableNetworkInfo(world, target);
            if (info == null) {
                hideTitleIfNeeded(playerRef, state);
                return;
            }
            String tierName = info.minTier == info.maxTier
                    ? formatTierName(info.minTier)
                    : "Mixed";
            title = info.cableCount > 1
                    ? tierName + " Item Cable (" + info.cableCount + "x)"
                    : tierName + " Item Cable";
            subtitle = "Max: " + info.maxTransfer + " items/s";
            targetKind = TargetKind.ITEM_CABLE;
        } else {
            hideTitleIfNeeded(playerRef, state);
            return;
        }

        // Replace a title immediately when the target changes; otherwise refresh changed or aging text.
        boolean targetChanged = state.lastTargetX != effectiveTarget.getX()
                || state.lastTargetY != effectiveTarget.getY()
                || state.lastTargetZ != effectiveTarget.getZ()
                || state.lastTargetKind != targetKind;
        if (targetChanged && state.visible) {
            EventTitleUtil.hideEventTitleFromPlayer(playerRef, 0.05f);
            state.visible = false;
        }

        boolean isFurnace = targetKind == TargetKind.FURNACE;
        long updateInterval = isFurnace ? FURNACE_UPDATE_INTERVAL_MS : SOLAR_UPDATE_INTERVAL_MS;
        boolean textChanged = !title.equals(state.lastTitle) || !subtitle.equals(state.lastSubtitle);

        long now = System.currentTimeMillis();
        if (!state.visible || textChanged || now - state.lastShownMs >= updateInterval) {
            EventTitleUtil.showEventTitleToPlayer(
                    playerRef,
                    Message.raw(title),
                    Message.raw(subtitle),
                    false);
            state.lastTitle = title;
            state.lastSubtitle = subtitle;
            state.lastShownMs = now;
            state.visible = true;
            state.lastTargetX = effectiveTarget.getX();
            state.lastTargetY = effectiveTarget.getY();
            state.lastTargetZ = effectiveTarget.getZ();
            state.lastTargetKind = targetKind;
        }
    }

    /** Retrieves or creates the last-title state for a player. */
    private DisplayState getDisplayState(PlayerRef playerRef) {
        UUID playerId = playerRef.getUuid();
        DisplayState state = displayStates.get(playerId);
        if (state == null) {
            state = new DisplayState();
            displayStates.put(playerId, state);
        }
        return state;
    }

    /** Hides the contextual title only if this system previously showed it. */
    private void hideTitleIfNeeded(PlayerRef playerRef, DisplayState state) {
        if (!state.visible) {
            return;
        }
        EventTitleUtil.hideEventTitleFromPlayer(playerRef, 0.1f);
        state.visible = false;
    }

    /** Dispatches updates to the open page using its current block and machine components. */
    private void updateCustomPage(Player player, PlayerRef playerRef, Store<EntityStore> store, World world) {
        CustomUIPage page = player.getPageManager().getCustomPage();
        if (page == null) {
            return;
        }

        ChunkStore chunkStoreWrapper = world.getChunkStore();
        Store<ChunkStore> chunkStore = chunkStoreWrapper == null ? null : chunkStoreWrapper.getStore();
        if (chunkStore == null) {
            return;
        }

        try {
            // Resolve by world position first for pages whose block can be replaced during upgrades.
            if (page instanceof BatteryPage) {
                BatteryPage batteryPage = (BatteryPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, batteryPage);
                if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.BATTERY) {
                    batteryPage.update(node);
                }
            } else if (page instanceof SolarPage) {
                SolarPage solarPage = (SolarPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, solarPage);
                if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.SOLAR) {
                    solarPage.update(node);
                }
            } else if (page instanceof WindPage) {
                WindPage windPage = (WindPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, windPage);
                if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.WIND) {
                    windPage.update(node);
                }
            } else if (page instanceof CablePage) {
                // Cable pages read their component directly from the tracked block reference.
                CablePage cablePage = (CablePage) page;
                Ref<ChunkStore> ref = cablePage.getBlockRef();
                if (ref != null && ref.isValid()) {
                    EnergyNodeComponent node = chunkStore.getComponent(ref, energyType);
                    if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.CABLE) {
                        cablePage.update(node);
                    }
                }
            } else if (page instanceof ItemCablePage) {
                ItemCablePage itemCablePage = (ItemCablePage) page;
                Ref<ChunkStore> ref = itemCablePage.getBlockRef();
                if (ref != null && ref.isValid()) {
                    ItemNodeComponent node = chunkStore.getComponent(ref, itemType);
                    if (node != null) {
                        itemCablePage.update(node);
                    }
                }
            } else if (page instanceof CableUpgradePage) {
                CableUpgradePage cableUpgradePage = (CableUpgradePage) page;
                cableUpgradePage.update(world, store);
            } else if (page instanceof ItemNetworkPriorityPage) {
                ItemNetworkPriorityPage priorityPage = (ItemNetworkPriorityPage) page;
                priorityPage.update();
            } else if (page instanceof FurnacePage) {
                // The furnace page owns its node lookup because it uses a processing bench.
                FurnacePage furnacePage = (FurnacePage) page;
                EnergyNodeComponent node = furnacePage.ensureNode(world);
                if (node != null && node.getNodeType() == EnergyNodeComponent.NodeType.FURNACE) {
                    furnacePage.update(node);
                }
            } else if (page instanceof OreCrusherPage) {
                // Processing machines display both energy and machine progress components.
                OreCrusherPage oreCrusherPage = (OreCrusherPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, oreCrusherPage);
                MachineComponent machine = resolveMachineForPage(world, chunkStore, oreCrusherPage);
                if (node != null && machine != null) {
                    oreCrusherPage.update(node, machine);
                }
            } else if (page instanceof AlloySmelterPage) {
                AlloySmelterPage alloySmelterPage = (AlloySmelterPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, alloySmelterPage);
                MachineComponent machine = resolveMachineForPage(world, chunkStore, alloySmelterPage);
                if (node != null && machine != null) {
                    alloySmelterPage.update(node, machine, false);
                }
            } else if (page instanceof QuarryPage) {
                QuarryPage quarryPage = (QuarryPage) page;
                EnergyNodeComponent node = resolveEnergyForPage(world, chunkStore, quarryPage);
                if (node != null && EnergyNodeComponent.isMachineLike(node.getNodeType())) {
                    AreaMachineComponent machine = resolveAreaMachineForPage(world, chunkStore, quarryPage);
                    if (machine != null) {
                        quarryPage.update(node, machine);
                    }
                }
            }
        } catch (IllegalStateException e) {
            // A stale block reference can become invalid while the page is open.
            dismissCustomPage(player, playerRef, store);
        }
    }

    private EnergyNodeComponent resolveEnergyForPage(
            World world,
            Store<ChunkStore> chunkStore,
            GenericMachineUi<?> page) {
        if (world == null || chunkStore == null || page == null || energyType == null) {
            return null;
        }
        Ref<ChunkStore> ref = page.getBlockRef();
        if (ref != null && ref.isValid()) {
            try {
                EnergyNodeComponent direct = chunkStore.getComponent(ref, energyType);
                if (direct != null) {
                    return direct;
                }
            } catch (IllegalStateException ignored) {
                // Fall back to world position lookup when ref becomes stale.
            }
        }
        Vector3i pos = page.getBlockPosition();
        if (pos == null && ref != null) {
            pos = BlockComponentCompat.findBlockPosition(world, ref);
            if (pos != null) {
                page.setBlockPosition(pos);
            }
        }
        if (pos == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), energyType);
    }

    private MachineComponent resolveMachineForPage(
            World world,
            Store<ChunkStore> chunkStore,
            GenericMachineUi<?> page) {
        if (world == null || chunkStore == null || page == null || machineType == null) {
                    LOGGER.at(Level.WARNING)
                        .log("Can't resolve machine. Missing data: world=%s chunkStore=%s page=%s machineType=%s ",
                            world,
                            chunkStore,
                            page,
                            machineType
                        );
            return null;
        }
        Ref<ChunkStore> ref = page.getBlockRef();
        if (ref != null && ref.isValid()) {
            try {
                MachineComponent direct = chunkStore.getComponent(ref, machineType);
                if (direct != null) {
                    return direct;
                }
            } catch (IllegalStateException ignored) {
                // Fall back to world position lookup when ref becomes stale.
                    LOGGER.at(Level.WARNING).log("IllegalStateException at resolveMachineForPage");
            }
        }
        Vector3i pos = page.getBlockPosition();
        if (pos == null && ref != null) {
            pos = BlockComponentCompat.findBlockPosition(world, ref);
            if (pos != null) {
                page.setBlockPosition(pos);
            }
        }
        if (pos == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        return BlockComponentCompat.get(world, pos.getX(), pos.getY(), pos.getZ(), machineType);
    }

    private AreaMachineComponent resolveAreaMachineForPage(
            World world,
            Store<ChunkStore> chunkStore,
            GenericMachineUi<?> page) {
        if (world == null || chunkStore == null || page == null || areaMachineType == null) {
            return null;
        }
        Vector3i pos = page.resolveBlockPosition(world);
        if (pos != null) {
            AreaMachineComponent machine = getAreaMachineAt(world, pos.getX(), pos.getY(), pos.getZ());
            if (machine != null) {
                return machine;
            }
        }
        Ref<ChunkStore> ref = page.resolveBlockRef(world);
        if (ref == null || !ref.isValid()) {
            return null;
        }
        return chunkStore.getComponent(ref, areaMachineType);
    }

    /** Requests dismissal when the page can no longer safely resolve its block. */
    private void dismissCustomPage(Player player, PlayerRef playerRef, Store<EntityStore> store) {
        if (player == null || playerRef == null) {
            return;
        }
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null || !playerEntityRef.isValid()) {
            return;
        }
        try {
            player.getPageManager().handleLegacyCustomPageEvent(
                    playerEntityRef,
                    store,
                    new CustomPageEvent(CustomPageEventType.Dismiss, ""));
        } catch (Throwable ignored) {
        }
    }

    /** Manages the optional furnace HUD using window, node and display grace periods. */
    private void updateFurnaceHud(Player player, PlayerRef playerRef, World world) {
        FurnaceHudState state = getFurnaceHudState(playerRef);
        HudManager hudManager = player.getHudManager();
        if (!ENABLE_FURNACE_HUD) {
            if (hudManager != null && state.visible) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, hudManager.getCustomHud(FurnaceHud.KEY));
            }
            return;
        }
        if (hudManager == null) {
            if (state.visible) {
                state.visible = false;
                state.hud.resetCache();
            }
            return;
        }
        CustomUIHud activeHud = hudManager.getCustomHud(FurnaceHud.KEY);
        CustomUIPage openPage = player.getPageManager().getCustomPage();
        if (openPage instanceof FurnacePage) {
            hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            return;
        }
        ProcessingBenchWindow window = getOpenFurnaceWindow(player);
        long now = System.currentTimeMillis();
        if (window == null) {
            state.windowOpen = false;
            if (state.visible && now - state.lastWindowSeenMs > FURNACE_WINDOW_GRACE_MS) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            }
            return;
        }
        state.lastWindowSeenMs = now;
        if (!state.windowOpen) {
            state.windowOpen = true;
            state.windowOpenedMs = now;
        }
        if (now - state.windowOpenedMs < FURNACE_HUD_MIN_OPEN_MS) {
            if (state.visible) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            }
            return;
        }

        Vector3i basePos = resolveBenchBasePosition(world, window);
        if (basePos == null) {
            if (state.visible && now - state.lastWindowSeenMs > FURNACE_WINDOW_GRACE_MS) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            }
            return;
        }

        long chunkIndex = ChunkUtil.indexChunkFromBlock(basePos.getX(), basePos.getZ());
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            if (state.visible && now - state.lastWindowSeenMs > FURNACE_WINDOW_GRACE_MS) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            }
            return;
        }

        EnergyNodeComponent node = getEnergyNodeAt(
                world, basePos.getX(), basePos.getY(), basePos.getZ());
        if ((node == null || node.getCapacity() <= 0) && basePos.getY() > ChunkUtil.MIN_Y) {
            EnergyNodeComponent belowNode = getEnergyNodeAt(
                    world, basePos.getX(), basePos.getY() - 1, basePos.getZ());
            if (belowNode != null) {
                node = belowNode;
            }
        }
        boolean validNode = node != null
                && node.getNodeType() == EnergyNodeComponent.NodeType.FURNACE
                && node.getCapacity() > 0;
        if (!validNode) {
            if (state.visible && now - state.lastValidNodeSeenMs > FURNACE_NODE_GRACE_MS) {
                hideFurnaceHudIfOwned(state, playerRef, hudManager, activeHud);
            }
            return;
        }
        state.lastValidNodeSeenMs = now;

        // Do not replace another system's custom HUD.
        if (!canUseFurnaceHud(activeHud, state)) {
            state.visible = false;
            state.hud.resetCache();
            return;
        }

        if (!state.visible) {
            state.hud.resetCache();
            hudManager.addCustomHud(playerRef, state.hud);
            state.visible = true;
            state.lastHudShownMs = now;
            return;
        }

        if (now - state.lastHudShownMs < FURNACE_HUD_SHOW_GRACE_MS) {
            return;
        }

        CustomUIHud currentHud = hudManager.getCustomHud(FurnaceHud.KEY);
        if (currentHud != state.hud) {
            state.visible = false;
            state.hud.resetCache();
            return;
        }

        state.hud.update(node);
    }

    /** Retrieves or creates the furnace HUD state for one player. */
    private FurnaceHudState getFurnaceHudState(PlayerRef playerRef) {
        UUID playerId = playerRef.getUuid();
        FurnaceHudState state = furnaceHudStates.get(playerId);
        if (state == null) {
            state = new FurnaceHudState(new FurnaceHud(playerRef));
            furnaceHudStates.put(playerId, state);
        }
        return state;
    }

    /** Finds an open processing window belonging to a tiered electric furnace. */
    private ProcessingBenchWindow getOpenFurnaceWindow(Player player) {
        for (Window window : player.getWindowManager().getWindows()) {
            if (!(window instanceof ProcessingBenchWindow)) {
                continue;
            }
            ProcessingBenchWindow benchWindow = (ProcessingBenchWindow) window;
            if (benchWindow.getBlockType() == null || benchWindow.getBlockType().getId() == null) {
                continue;
            }
            String blockId = benchWindow.getBlockType().getId();
            MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
            if (asset != null && HyProTechIds.BLOCK_ELECTRIC_FURNACE.equalsIgnoreCase(asset.getBaseBlockId())) {
                return benchWindow;
            }
            if (HyProTechIds.BLOCK_ELECTRIC_FURNACE.equalsIgnoreCase(
                    MachineUpgradeAsset.extractCleanBlockId(blockId))) {
                return benchWindow;
            }
        }
        return null;
    }

    /** Uses the base position of a multiblock bench, falling back to its window coordinates. */
    @SuppressWarnings("removal")
    private Vector3i resolveBenchBasePosition(World world, ProcessingBenchWindow window) {
        int x = window.getX();
        int y = window.getY();
        int z = window.getZ();
        BlockPosition baseBlock = BlockAccessor.resolveBaseBlock(world, new BlockPosition(x, y, z));
        if (baseBlock != null) {
            return new Vector3i(baseBlock.x, baseBlock.y, baseBlock.z);
        }
        return new Vector3i(x, y, z);
    }

    /** Tracks the last contextual title and target to limit redundant UI updates. */
    private static final class DisplayState {
        private String lastTitle = "";
        private String lastSubtitle = "";
        private long lastShownMs;
        private boolean visible;
        private int lastTargetX = Integer.MIN_VALUE;
        private int lastTargetY = Integer.MIN_VALUE;
        private int lastTargetZ = Integer.MIN_VALUE;
        private TargetKind lastTargetKind;
    }

    /** Tracks HUD ownership and timestamps used by furnace display grace periods. */
    private static final class FurnaceHudState {
        private final FurnaceHud hud;
        private boolean visible;
        private long lastWindowSeenMs;
        private boolean windowOpen;
        private long windowOpenedMs;
        private long lastValidNodeSeenMs;
        private long lastHudShownMs;

        private FurnaceHudState(FurnaceHud hud) {
            this.hud = hud;
        }
    }

    /** Allows a furnace HUD only when the HUD slot is empty or already owned by this system. */
    private boolean canUseFurnaceHud(CustomUIHud activeHud, FurnaceHudState state) {
        return activeHud == null || activeHud == state.hud;
    }

    /** Resets the HUD only if it is still the one installed by this system. */
    private void hideFurnaceHudIfOwned(
            FurnaceHudState state,
            PlayerRef playerRef,
            HudManager hudManager,
            CustomUIHud activeHud) {
        if (!state.visible) {
            return;
        }
        if (hudManager != null && activeHud == state.hud) {
            hudManager.resetHud(playerRef);
        }
        state.visible = false;
        state.hud.resetCache();
    }

    /** Aggregates connected same-color energy cables, honoring both ends' side settings. */
    private CableNetworkInfo getCableNetworkInfo(World world, Vector3i target) {
        if (world == null || target == null) {
            return null;
        }
        CableNetworkInfo info = new CableNetworkInfo();
        Deque<Vector3i> queue = new ArrayDeque<>();
        Long2ObjectMap<IntOpenHashSet> visited = new Long2ObjectOpenHashMap<>();

        if (!markVisited(visited, target.getX(), target.getY(), target.getZ())) {
            return null;
        }
        queue.add(target);

        // Traverse the connected cable graph and aggregate capacity and the lowest transfer limit.
        while (!queue.isEmpty()) {
            Vector3i pos = queue.removeFirst();
            EnergyNodeComponent node = getEnergyNodeAt(world, pos.getX(), pos.getY(), pos.getZ());
            if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.CABLE) {
                continue;
            }

            if (info.cableCount == 0) {
                info.cableColor = node.getCableColor();
                info.maxTransfer = node.getMaxTransfer();
            } else {
                info.maxTransfer = Math.min(info.maxTransfer, node.getMaxTransfer());
            }
            int tier = resolveBlockTier(world, pos.getX(), pos.getY(), pos.getZ(), node.getCableTier());
            info.minTier = Math.min(info.minTier, tier);
            info.maxTier = Math.max(info.maxTier, tier);
            info.cableCount++;
            info.totalEnergy += node.getEnergy();
            info.totalCapacity += node.getCapacity();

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

                EnergyNodeComponent neighbor = getEnergyNodeAt(world, nx, ny, nz);
                EnergySide neighborSide = side.opposite();
                if (neighbor != null
                        && neighbor.getNodeType() == EnergyNodeComponent.NodeType.CABLE
                        && neighbor.getCableColor() == info.cableColor
                        && canCableConnect(neighbor, neighborSide)) {
                    queue.add(new Vector3i(nx, ny, nz));
                }
            }
        }

        return info.cableCount > 0 ? info : null;
    }

    /** A cable side connects when either input or output is enabled. */
    private boolean canCableConnect(EnergyNodeComponent node, EnergySide side) {
        return node.allowsInput(side) || node.allowsOutput(side);
    }

    /** Tracks a visited position by chunk and block index to prevent traversal cycles. */
    private boolean markVisited(Long2ObjectMap<IntOpenHashSet> visited, int x, int y, int z) {
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        int localX = ChunkUtil.localCoordinate((long) x);
        int localZ = ChunkUtil.localCoordinate((long) z);
        int blockIndex = BlockComponentCompat.index(localX, y, localZ);

        IntOpenHashSet set = visited.get(chunkIndex);
        if (set == null) {
            set = new IntOpenHashSet();
            visited.put(chunkIndex, set);
        }
        return set.add(blockIndex);
    }

    /** Looks up an energy component at the given block. */
    private EnergyNodeComponent getEnergyNodeAt(World world, int x, int y, int z) {
        return getComponentAt(world, x, y, z, energyType);
    }

    /** Looks up an item-network component at the given block. */
    private ItemNodeComponent getItemNodeAt(World world, int x, int y, int z) {
        return getComponentAt(world, x, y, z, itemType);
    }

    /** Looks up a machine component at the given block. */
    private MachineComponent getMachineAt(World world, int x, int y, int z) {
        return getComponentAt(world, x, y, z, machineType);
    }

    private AreaMachineComponent getAreaMachineAt(World world, int x, int y, int z) {
        return getComponentAt(world, x, y, z, areaMachineType);
    }

    /** Reads a component from a loaded block holder or live reference, removing stale references. */
    private <T extends Component<ChunkStore>> T getComponentAt(
            World world,
            int x,
            int y,
            int z,
            ComponentType<ChunkStore, T> type) {
        if (world == null || type == null) {
            return null;
        }
        if (y < ChunkUtil.MIN_Y || y >= ChunkUtil.HEIGHT) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        ChunkStore chunkStore = world.getChunkStore();
        if (chunkStore == null) {
            return null;
        }
        try {
            return BlockComponentCompat.get(world, x, y, z, type);
        } catch (IllegalStateException ex) {
            BlockComponentCompat.removeInvalidReferences(world, chunkIndex);
            return null;
        }
    }

    /** Aggregates adjacent item cables and their tier and transfer limits for the title. */
    private ItemCableNetworkInfo getItemCableNetworkInfo(World world, Vector3i target) {
        if (world == null || target == null) {
            return null;
        }

        ItemCableNetworkInfo info = new ItemCableNetworkInfo();
        Deque<Vector3i> queue = new ArrayDeque<>();
        Long2ObjectMap<IntOpenHashSet> visited = new Long2ObjectOpenHashMap<>();

        if (!markVisited(visited, target.getX(), target.getY(), target.getZ())) {
            return null;
        }
        queue.add(target);

        while (!queue.isEmpty()) {
            Vector3i pos = queue.removeFirst();
            ItemNodeComponent node = getItemNodeAt(world, pos.getX(), pos.getY(), pos.getZ());
            if (node == null) {
                continue;
            }

            int tier = resolveBlockTier(world, pos.getX(), pos.getY(), pos.getZ(), node.getCableTier());
            info.addCable(node, tier);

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
                ItemNodeComponent neighbor = getItemNodeAt(world, nx, ny, nz);
                if (neighbor != null) {
                    queue.add(new Vector3i(nx, ny, nz));
                }
            }
        }

        return info.cableCount > 0 ? info : null;
    }

    // Hytale Server API 0.7.5: чтение BlockType через загруженный чанк (BlockAccessor.loaded)
    private String resolveBlockIdAt(World world, int x, int y, int z) {
        if (world == null || y < ChunkUtil.MIN_Y || y >= ChunkUtil.HEIGHT) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(x, z);
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return null;
        }
        BlockType blockType = accessor.getBlockType(x, y, z);
        return blockType == null ? null : blockType.getId();
    }

    private int resolveBlockTier(World world, int x, int y, int z, int fallbackTier) {
        String blockId = resolveBlockIdAt(world, x, y, z);
        if (blockId != null && !blockId.isEmpty()) {
            MachineUpgradeAsset asset = MachineUpgradeAsset.findForBlockId(blockId);
            if (asset != null) {
                int parsed = asset.resolveTierFromBlockId(blockId);
                if (parsed >= 0) {
                    return parsed;
                }
            }
        }
        return Math.max(0, fallbackTier);
    }

    private static String formatTierName(int tier) {
        return tier <= 0 ? "Basic" : "Tier " + tier;
    }

    /** Categories whose target changes require a contextual title refresh. */
    private enum TargetKind {
        SOLAR,
        WIND,
        CABLE,
        BATTERY,
        FURNACE,
        ITEM_CABLE
    }

    /** Aggregate energy-cable values displayed for the targeted network. */
    private static final class CableNetworkInfo {
        private int cableCount;
        private int totalEnergy;
        private int totalCapacity;
        private int maxTransfer = Integer.MAX_VALUE;
        private int cableColor;
        private int minTier = Integer.MAX_VALUE;
        private int maxTier = Integer.MIN_VALUE;
    }

    /** Aggregate item-cable count, tier range and minimum transfer limit. */
    private static final class ItemCableNetworkInfo {
        private int cableCount;
        private int maxTransfer = Integer.MAX_VALUE;
        private int minTier = Integer.MAX_VALUE;
        private int maxTier = Integer.MIN_VALUE;

        /** Includes one cable in the aggregate, retaining the network's lowest transfer limit. */
        private void addCable(ItemNodeComponent node, int tier) {
            cableCount++;
            maxTransfer = Math.min(maxTransfer, node.getMaxTransfer());
            minTier = Math.min(minTier, tier);
            maxTier = Math.max(maxTier, tier);
        }
    }
}
