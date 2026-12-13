package HyProTechTeam.ui;

import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergySide;
import HyProTechTeam.energy.EnergyUnits;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

/** Displays battery status and allows side configuration and tier upgrades. */
public class BatteryPage extends GenericMachineUi<SideToggleEvent> {
    private static final String ACTION_TOGGLE = "Toggle";
    private static final String PAGE_LAYOUT = "HyProTech_Battery_Rack_S.ui";
    private static final long UPDATE_INTERVAL_MS = 250L;

    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;

    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastMaxTransfer = Integer.MIN_VALUE;
    private int lastInputMask = Integer.MIN_VALUE;
    private int lastOutputMask = Integer.MIN_VALUE;
    private int lastConnectedMask = Integer.MIN_VALUE;
    private long lastUpdateMs;

    public BatteryPage(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType) {
        super(playerRef, blockRef, SideToggleEvent.CODEC);
        this.energyType = energyType;
    }

    @Override
    protected String getDefaultBaseBlockId() {
        return HyProTechIds.BLOCK_BATTERY;
    }

    @Override
    protected String getTierLabelSelector() {
        return "#BatteryTier";
    }

    @Override
    protected String getNextTierLabelSelector() {
        return "#BatteryNextTier";
    }

    @Override
    protected String getUpgradeStatsSelector() {
        return "#BatteryUpgradeStats";
    }

    /** Loads the battery layout, binds controls and populates the initial state. */
    @Override
    public void build(
            Ref<EntityStore> playerEntityRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append(PAGE_LAYOUT);
        bindSideButtons(uiEventBuilder);
        bindUpgradeButton(uiEventBuilder);

        World world = getWorld(store);
        ItemContainer inventory = getCombinedInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Dispatches side toggles and upgrade requests from the page. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerEntityRef, Store<EntityStore> store, SideToggleEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }

        String action = data.getAction();
        if (ACTION_TOGGLE.equalsIgnoreCase(action)) {
            handleToggle(store, data);
            return;
        }
        if (ACTION_UPGRADE.equalsIgnoreCase(action)) {
            if (!executeUpgrade(playerEntityRef, store)) {
                sendUpdate(new UICommandBuilder());
                return;
            }
            World world = getWorld(store);
            EnergyNodeComponent node = resolveBatteryNode(world);
            if (node != null) {
                update(node, true);
            } else {
                sendUpdate(new UICommandBuilder());
            }
        }
    }

    /** Cycles the selected battery side and persists the updated energy node. */
    private void handleToggle(Store<EntityStore> store, SideToggleEvent data) {
        if (store == null || data == null) {
            return;
        }
        EnergySide side = EnergySide.fromName(data.getSide());
        if (side == null) {
            return;
        }

        World world = getWorld(store);
        if (world == null) {
            return;
        }

        EnergyNodeComponent node = resolveBatteryNode(world);
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.BATTERY) {
            return;
        }

        node.cycleSideMode(side);
        storeBatteryNode(world, node);
        update(node, true);
    }

    /** Requests a throttled refresh of the battery display. */
    public void update(EnergyNodeComponent node) {
        update(node, false);
    }

    /** Sends changed values, or forces an update immediately after an interaction. */
    private void update(EnergyNodeComponent node, boolean force) {
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.BATTERY) {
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
        boolean changed = updateForNode(update, node, world, inventory, force);
        if (changed) {
            sendUpdate(update);
        } else if (force) {
            sendUpdate(new UICommandBuilder());
        }
        lastUpdateMs = now;
    }

    /** Populates the page from the world or shows placeholders when the battery is unavailable. */
    private boolean updateForWorld(UICommandBuilder update, World world, ItemContainer inventory) {
        if (world == null) {
            showNoNode(update);
            return true;
        }
        EnergyNodeComponent node = resolveBatteryNode(world);
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.BATTERY) {
            showNoNode(update);
            return true;
        }
        return updateForNode(update, node, world, inventory, true);
    }

    /** Updates cached tier, energy, transfer, requirements and side settings when they change. */
    private boolean updateForNode(
            UICommandBuilder update,
            EnergyNodeComponent node,
            World world,
            ItemContainer inventory,
            boolean forceUpgradePanel) {
        boolean changed = false;

        int energy = node.getEnergy();
        int capacity = node.getCapacity();
        if (energy != lastEnergy || capacity != lastCapacity) {
            update.set("#BatteryEnergy.Text",
                    "Energy: " + EnergyUnits.formatEnergyWithCapacity(energy, capacity));
            lastEnergy = energy;
            lastCapacity = capacity;
            changed = true;
        }

        int maxTransfer = node.getMaxTransfer();
        if (maxTransfer != lastMaxTransfer) {
            update.set("#BatteryTransfer.Text",
                    "Max Transfer: " + EnergyUnits.formatJoulesPerSecond(maxTransfer));
            lastMaxTransfer = maxTransfer;
            changed = true;
        }

        if (updateUpgradePanel(update, world, inventory, forceUpgradePanel)) {
            changed = true;
        }

        int inputMask = node.getInputMask();
        int outputMask = node.getOutputMask();
        int connectedMask = node.getConnectedMask();
        if (inputMask != lastInputMask || outputMask != lastOutputMask || connectedMask != lastConnectedMask) {
            updateSideButtons(update, node);
            lastInputMask = inputMask;
            lastOutputMask = outputMask;
            lastConnectedMask = connectedMask;
            changed = true;
        }

        return changed;
    }

    @Override
    protected String buildNextTierStatsText(
            BlockType targetType,
            Holder<ChunkStore> targetPrototype,
            MachineUpgradeAsset asset,
            int nextTier) {
        int capacity = 0;
        int maxTransfer = 0;
        if (targetPrototype != null && energyType != null) {
            EnergyNodeComponent protoEnergy = targetPrototype.getComponent(energyType);
            if (protoEnergy != null) {
                capacity = protoEnergy.getCapacity();
                maxTransfer = protoEnergy.getMaxTransfer();
            }
        }
        return "Capacity: " + EnergyUnits.formatJoules(capacity)
                + " | Transfer: " + EnergyUnits.formatJoulesPerSecond(maxTransfer);
    }

    /** Clears battery-specific values when no corresponding energy node can be found. */
    private void showNoNode(UICommandBuilder update) {
        initUpgradePanelDefaults(update);
        update.set("#BatteryTier.Text", "Tier: -");
        update.set("#BatteryEnergy.Text", "Energy: -");
        update.set("#BatteryTransfer.Text", "Max Transfer: -");
        update.set("#BatteryNextTier.Text", "Next: -");
        update.set("#BatteryUpgradeStats.Text", "");
        update.set("#UpgradeButton.Text", "No Battery");
        update.set("#UpgradeReqEmpty.Text", "No battery found.");
        update.set("#UpgradeReqEmpty.Visible", true);
    }

    /** Binds each directional control to a side-toggle event. */
    private void bindSideButtons(UIEventBuilder uiEventBuilder) {
        for (EnergySide side : EnergySide.VALUES) {
            EventData data = EventData.of("Action", ACTION_TOGGLE).append("Side", side.name());
            uiEventBuilder.addEventBinding(CustomUIEventBindingType.Activating, sideId(side), data);
        }
    }

    /** Shows connected sides and their current input/output mode. */
    private void updateSideButtons(UICommandBuilder update, EnergyNodeComponent node) {
        for (EnergySide side : EnergySide.VALUES) {
            boolean connected = node.isSideConnected(side);
            update.set(sideId(side) + ".Visible", connected);
            if (connected) {
                update.set(sideId(side) + ".Text",
                        side.label() + ": " + node.getSideMode(side).label());
            }
        }
    }

    private String sideId(EnergySide side) {
        return "#Side" + side.label();
    }

    private EnergyNodeComponent resolveBatteryNode(World world) {
        if (energyType != null) {
            EnergyNodeComponent node = resolveBlockComponent(world, energyType);
            if (node != null) {
                return node;
            }
        }
        return resolveEnergyNode(world);
    }

    private void storeBatteryNode(World world, EnergyNodeComponent node) {
        if (energyType != null) {
            storeBlockComponent(world, energyType, node);
            return;
        }
        storeEnergyNode(world, node);
    }
}
