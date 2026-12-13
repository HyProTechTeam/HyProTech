package HyProTechTeam.ui;

import HyProTechTeam.HyProTechIds;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.energy.EnergyUnits;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

/** Displays solar panel status and handles tier upgrades. */
public class SolarPage extends GenericMachineUi<SolarUpgradeEvent> {
    private static final String PAGE_LAYOUT = "HyProTech_Solar.ui";
    private static final long UPDATE_INTERVAL_MS = 250L;

    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;

    private int lastEnergy = Integer.MIN_VALUE;
    private int lastCapacity = Integer.MIN_VALUE;
    private int lastGeneration = Integer.MIN_VALUE;
    private long lastUpdateMs;

    public SolarPage(
            PlayerRef playerRef,
            Ref<ChunkStore> blockRef,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType) {
        super(playerRef, blockRef, SolarUpgradeEvent.CODEC);
        this.energyType = energyType;
    }

    @Override
    protected String getDefaultBaseBlockId() {
        return HyProTechIds.BLOCK_SOLAR_PANEL;
    }

    @Override
    protected String getTierLabelSelector() {
        return "#SolarTier";
    }

    @Override
    protected String getNextTierLabelSelector() {
        return "#SolarNextTier";
    }

    @Override
    protected String getUpgradeStatsSelector() {
        return "#SolarUpgradeStats";
    }

    /** Loads the layout, binds the upgrade button and populates the initial values. */
    @Override
    public void build(
            Ref<EntityStore> playerEntityRef,
            UICommandBuilder uiCommandBuilder,
            UIEventBuilder uiEventBuilder,
            Store<EntityStore> store) {
        uiCommandBuilder.append(PAGE_LAYOUT);
        bindUpgradeButton(uiEventBuilder);

        World world = getWorld(store);
        ItemContainer inventory = getCombinedInventory(store);
        updateForWorld(uiCommandBuilder, world, inventory);
    }

    /** Handles the page's upgrade action. */
    @Override
    public void handleDataEvent(Ref<EntityStore> playerEntityRef, Store<EntityStore> store, SolarUpgradeEvent data) {
        if (data == null || data.getAction() == null) {
            return;
        }
        if (!ACTION_UPGRADE.equalsIgnoreCase(data.getAction())) {
            return;
        }
        if (!executeUpgrade(playerEntityRef, store)) {
            sendUpdate(new UICommandBuilder());
            return;
        }
        World world = getWorld(store);
        EnergyNodeComponent node = resolveSolarNode(world);
        if (node != null) {
            update(node, true);
        } else {
            sendUpdate(new UICommandBuilder());
        }
    }

    /** Requests a throttled refresh of the displayed node values. */
    public void update(EnergyNodeComponent node) {
        update(node, false);
    }

    /** Sends changed values, allowing immediate refresh after an upgrade. */
    private void update(EnergyNodeComponent node, boolean force) {
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.SOLAR) {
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
        boolean changed = updateForNode(update, world, node, inventory, force);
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
        EnergyNodeComponent node = resolveSolarNode(world);
        if (node == null || node.getNodeType() != EnergyNodeComponent.NodeType.SOLAR) {
            showNoNode(update);
            return true;
        }
        return updateForNode(update, world, node, inventory, true);
    }

    /** Updates tier, energy, configured output and upgrade requirements when they change. */
    private boolean updateForNode(
            UICommandBuilder update,
            World world,
            EnergyNodeComponent node,
            ItemContainer inventory,
            boolean forceUpgradePanel) {
        boolean changed = false;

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

        if (updateUpgradePanel(update, world, inventory, forceUpgradePanel)) {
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
        int generation = 0;
        if (targetPrototype != null && energyType != null) {
            EnergyNodeComponent protoEnergy = targetPrototype.getComponent(energyType);
            if (protoEnergy != null) {
                capacity = protoEnergy.getCapacity();
                generation = protoEnergy.getGeneration();
            }
        }
        return "Capacity: " + EnergyUnits.formatJoules(capacity)
                + " | Output: " + EnergyUnits.formatWatts(generation);
    }

    /** Clears the display when no solar panel node is available. */
    private void showNoNode(UICommandBuilder update) {
        initUpgradePanelDefaults(update);
        update.set("#SolarTier.Text", "Tier: -");
        update.set("#SolarEnergy.Text", "Energy: -");
        update.set("#SolarGeneration.Text", "Output: -");
        update.set("#SolarNextTier.Text", "Next: -");
        update.set("#SolarUpgradeStats.Text", "");
        update.set("#UpgradeButton.Text", "No Panel");
        update.set("#UpgradeReqEmpty.Text", "No solar panel found.");
        update.set("#UpgradeReqEmpty.Visible", true);
    }

    private EnergyNodeComponent resolveSolarNode(World world) {
        if (energyType != null) {
            EnergyNodeComponent node = resolveBlockComponent(world, energyType);
            if (node != null) {
                return node;
            }
        }
        return resolveEnergyNode(world);
    }
}
