package HyProTechTeam.machine;

import HyProTechTeam.BlockComponentCompat;
import HyProTechTeam.MachineUpgradeAsset;
import HyProTechTeam.energy.EnergyNodeComponent;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.chunk.WorldChunk;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import com.hypixel.hytale.logger.HytaleLogger;
import java.util.logging.Level;

/** Ticks machine blocks in loaded chunks and persists component changes. */
public class MachineSystem extends EntityTickingSystem<ChunkStore> {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    private final ComponentType<ChunkStore, MachineComponent> machineType;
    private final ComponentType<ChunkStore, AreaMachineComponent> areaMachineType;
    private final ComponentType<ChunkStore, EnergyNodeComponent> energyType;

    public MachineSystem(
            ComponentType<ChunkStore, MachineComponent> machineType,
            ComponentType<ChunkStore, AreaMachineComponent> areaMachineType,
            ComponentType<ChunkStore, EnergyNodeComponent> energyType) {
        this.machineType = machineType;
        this.areaMachineType = areaMachineType;
        this.energyType = energyType;
    }

    /** Processes chunks with both world and block-component data. */
    @Override
    public Query<ChunkStore> getQuery() {
        return Archetype.of(WorldChunk.getComponentType());
    }

    /** Serializes ticks that may mutate shared world and chunk state. */
    @Override
    public boolean isParallel(int total, int chunkSize) {
        // Machine ticks can update shared world and chunk state.
        return false;
    }

    /** Ticks machine holders and references and removes stale or duplicate chunk entries. */
    @Override
    public void tick(
            float delta,
            int entityIndex,
            ArchetypeChunk<ChunkStore> chunk,
            Store<ChunkStore> store,
            CommandBuffer<ChunkStore> commandBuffer) {
        WorldChunk worldChunk = chunk.getComponent(entityIndex, WorldChunk.getComponentType());
        if (worldChunk == null) {
            return;
        }
        ChunkStore chunkStore = store.getExternalData();
        World world = chunkStore == null ? null : chunkStore.getWorld();
        if (world == null) {
            return;
        }

        int chunkX = worldChunk.getX();
        int chunkZ = worldChunk.getZ();
        BlockComponentCompat.ChunkView blockComponents = BlockComponentCompat.ChunkView.of(world, chunkX, chunkZ);
        if (blockComponents == null) {
            return;
        }

        IntArrayList duplicateHolders = new IntArrayList();
        IntArrayList invalidReferences = new IntArrayList();
        Ref<ChunkStore> chunkRef = chunk.getReferenceTo(entityIndex);

        BlockComponentCompat.forEachBlock(store, chunkRef, (blockIndex, holder, ref) -> {
            if (ref != null && !ref.isValid()) {
                invalidReferences.add(blockIndex);
                return;
            }
            if (ref != null && holder != null) {
                if (areaMachineType != null) {
                    AreaMachineComponent holderAreaMachine = holder.getComponent(areaMachineType);
                    if (holderAreaMachine != null) {
                        store.putComponent(ref, areaMachineType, holderAreaMachine);
                    }
                }
                MachineComponent holderMachine = holder.getComponent(machineType);
                if (holderMachine != null) {
                    store.putComponent(ref, machineType, holderMachine);
                }
                EnergyNodeComponent holderEnergy = holder.getComponent(energyType);
                if (holderEnergy != null) {
                    store.putComponent(ref, energyType, holderEnergy);
                }
                duplicateHolders.add(blockIndex);
                return;
            }
            processBlock(blockComponents, commandBuffer, chunkStore, world, chunkX, chunkZ, blockIndex,
                    holder, ref, delta);
        });

        boolean referencesChanged = false;
        for (int i = 0; i < invalidReferences.size(); i++) {
            int blockIndex = invalidReferences.getInt(i);
            Ref<ChunkStore> ref = blockComponents.getEntityReference(blockIndex);
            if (ref != null && !ref.isValid()) {
                blockComponents.removeEntityReference(blockIndex, ref);
                disableTickingAt(world, chunkX, chunkZ, blockIndex);
                referencesChanged = true;
            }
        }
        if (!duplicateHolders.isEmpty()) {
            for (int i = 0; i < duplicateHolders.size(); i++) {
                blockComponents.removeEntityHolder(duplicateHolders.getInt(i));
            }
            referencesChanged = true;
        }
        if (referencesChanged) {
            blockComponents.markNeedsSaving();
        }
    }

    /** Stops ticks for a stale reference when its chunk is still loaded. */
    private void disableTickingAt(World world, int chunkX, int chunkZ, int blockIndex) {
        if (world == null) {
            return;
        }
        int localX = BlockComponentCompat.localX(blockIndex);
        int localY = BlockComponentCompat.localY(blockIndex);
        int localZ = BlockComponentCompat.localZ(blockIndex);
        int worldX = ChunkUtil.worldCoordFromLocalCoord(chunkX, localX);
        int worldZ = ChunkUtil.worldCoordFromLocalCoord(chunkZ, localZ);
        long chunkIndex = ChunkUtil.indexChunkFromBlock(worldX, worldZ);
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return;
        }
        try {
            accessor.setTicking(worldX, localY, worldZ, false);
        } catch (Exception ignored) {
        }
    }

    /** Resolves a block's machine definition, updates its components, and runs one tick. */
    private void processBlock(
            BlockComponentCompat.ChunkView blockComponents,
            CommandBuffer<ChunkStore> commandBuffer,
            ChunkStore chunkStore,
            World world,
            int chunkX,
            int chunkZ,
            int blockIndex,
            Holder<ChunkStore> holder,
            Ref<ChunkStore> ref,
            float deltaSeconds) {
        if (world == null || (holder == null && ref == null)) {
            return;
        }
        BlockType blockType = getBlockTypeAt(world, chunkX, chunkZ, blockIndex);
        String blockId = blockType == null ? null : blockType.getId();

        AreaMachineComponent areaMachine = areaMachineType == null
                ? null
                : blockComponents.getComponent(blockIndex, areaMachineType);
        MachineComponent machine = areaMachine != null
                ? areaMachine
                : blockComponents.getComponent(blockIndex, machineType);

        MachineDefinition definition = machine == null ? null : MachineRegistry.getById(machine.getMachineId());

        if (definition == null) {
            definition = MachineRegistry.findByBlockId(blockId);
        }
        if (definition == null) {
            return;
        }

        // Older or newly placed blocks may need one or both components created.
        boolean changed = false;
        if (machine == null) {
            machine = definition.createMachineComponent();
            if (machine instanceof AreaMachineComponent && areaMachineType != null) {
                areaMachine = (AreaMachineComponent) machine;
            }
            if (machine.getMachineId() == null || machine.getMachineId().isEmpty()) {
                machine.setMachineId(definition.id());
            }
            writeMachineComponent(blockComponents, commandBuffer, holder, ref, machine, areaMachine);
            changed = true;
        } else if (!definition.id().equals(machine.getMachineId())) {
            machine.setMachineId(definition.id());
            changed = true;
        }

        EnergyNodeComponent energy = blockComponents.getComponent(blockIndex, energyType);
        if (energy == null) {
            energy = definition.createEnergyNode();
            putComponent(blockComponents, commandBuffer, holder, ref, energyType, energy);
            changed = true;
        }

        MachineUpgradeAsset upgradeAsset = MachineUpgradeAsset.findForBlockId(blockId);
        if (upgradeAsset != null) {
            int parsedTier = upgradeAsset.resolveTierFromBlockId(blockId);
            if (parsedTier >= 0 && machine.getTier() != parsedTier) {
                machine.setTier(parsedTier);
                changed = true;
            }
        }

        // Compare configuration before and after applying defaults so changes are saved.
        EnergyNodeComponent.NodeType beforeNodeType = energy == null ? null : energy.getNodeType();
        int beforeCapacity = energy == null ? 0 : energy.getCapacity();
        int beforeMaxTransfer = energy == null ? 0 : energy.getMaxTransfer();
        int beforeInputMask = energy == null ? 0 : energy.getInputMask();
        int beforeOutputMask = energy == null ? 0 : energy.getOutputMask();
        int beforeProgressMax = machine == null ? 0 : machine.getProgressMax();

        definition.configureDefaults(machine, energy);

        if (energy != null) {
            if (energy.getNodeType() != beforeNodeType
                    || energy.getCapacity() != beforeCapacity
                    || energy.getMaxTransfer() != beforeMaxTransfer
                    || energy.getInputMask() != beforeInputMask
                    || energy.getOutputMask() != beforeOutputMask) {
                changed = true;
            }
        }
        if (machine != null && machine.getProgressMax() != beforeProgressMax) {
            changed = true;
        }

        int worldX = ChunkUtil.worldCoordFromLocalCoord(chunkX, BlockComponentCompat.localX(blockIndex));
        int worldY = BlockComponentCompat.localY(blockIndex);
        int worldZ = ChunkUtil.worldCoordFromLocalCoord(chunkZ, BlockComponentCompat.localZ(blockIndex));

        // TODO Remove in 1.5.3/4
        if (definition instanceof QuarryMachine) {
            AreaMachineComponent area = blockComponents.getComponent(blockIndex, areaMachineType);
            if (area == null) {
                MachineComponent legacy = blockComponents.getComponent(blockIndex, machineType);
                area = (AreaMachineComponent) definition.createMachineComponent();
                if (legacy != null) {
                    area.setMachineId(legacy.getMachineId());
                    area.setTier(legacy.getTier());
                    area.setProgress(legacy.getProgress());
                    area.setProgressMax(legacy.getProgressMax());
                    area.setEnabled(legacy.isEnabled());
                    area.setWorking(legacy.isWorking());
                    area.setLastAnimTier(legacy.getLastAnimTier());
                    if (ref != null && commandBuffer != null) {
                        commandBuffer.removeComponent(ref, machineType);
                    } else {
                        BlockComponentCompat.remove(world, worldX, worldY, worldZ, machineType);
                    }
                }
                putComponent(blockComponents, commandBuffer, holder, ref, areaMachineType, area);
                changed = true;
            }
        }

        if (blockType == null || blockType == BlockType.EMPTY || blockId == null) {
            return;
        }
        if (!definition.matchesBlockId(blockId)) {
            return;
        }
        // The definition performs the machine-specific work and may mark its context dirty.
        MachineContext context = new MachineContext(
                world,
                chunkStore,
                blockComponents,
                worldX,
                worldY,
                worldZ,
                machine,
                energy);
        boolean tickChanged = definition.tick(context, deltaSeconds);
        if (tickChanged || context.isDirty()) {
            changed = true;
        }

        // Write through the command buffer for live entities, or directly to saved holders.
        if (changed) {
            if (ref != null && commandBuffer != null) {
                if (areaMachine != null && areaMachineType != null) {
                    commandBuffer.putComponent(ref, areaMachineType, areaMachine);
                } else if (machine != null) {
                    commandBuffer.putComponent(ref, machineType, machine);
                }
                if (energy != null) {
                    commandBuffer.putComponent(ref, energyType, energy);
                }
            } else if (holder != null) {
                if (areaMachine != null && areaMachineType != null) {
                    holder.putComponent(areaMachineType, areaMachine);
                } else if (machine != null) {
                    holder.putComponent(machineType, machine);
                }
                if (energy != null) {
                    holder.putComponent(energyType, energy);
                }
            }
            blockComponents.markNeedsSaving();
        }
    }

    private void writeMachineComponent(
            BlockComponentCompat.ChunkView blockComponents,
            CommandBuffer<ChunkStore> commandBuffer,
            Holder<ChunkStore> holder,
            Ref<ChunkStore> ref,
            MachineComponent machine,
            AreaMachineComponent areaMachine) {
        if (areaMachine != null && areaMachineType != null) {
            putComponent(blockComponents, commandBuffer, holder, ref, areaMachineType, areaMachine);
        } else if (machine != null) {
            putComponent(blockComponents, commandBuffer, holder, ref, machineType, machine);
        }
    }

    /** Converts a column-local index into world coordinates without loading a chunk. */
    private BlockType getBlockTypeAt(World world, int chunkX, int chunkZ, int blockIndex) {
        int localX = BlockComponentCompat.localX(blockIndex);
        int localY = BlockComponentCompat.localY(blockIndex);
        int localZ = BlockComponentCompat.localZ(blockIndex);

        int worldX = ChunkUtil.worldCoordFromLocalCoord(chunkX, localX);
        int worldZ = ChunkUtil.worldCoordFromLocalCoord(chunkZ, localZ);
        int worldY = localY;

        long chunkIndex = ChunkUtil.indexChunkFromBlock(worldX, worldZ);
        BlockAccessor accessor = BlockAccessor.loaded(world, chunkIndex);
        if (accessor == null) {
            return null;
        }

        return accessor.getBlockType(worldX, worldY, worldZ);
    }

    /** Adds a component to either representation of a block entity. */
    private <T extends Component<ChunkStore>> void putComponent(
            BlockComponentCompat.ChunkView blockComponents,
            CommandBuffer<ChunkStore> commandBuffer,
            Holder<ChunkStore> holder,
            Ref<ChunkStore> ref,
            ComponentType<ChunkStore, T> type,
            T component) {
        if (holder != null) {
            holder.putComponent(type, component);
            blockComponents.markNeedsSaving();
            return;
        }
        if (commandBuffer != null && ref != null) {
            commandBuffer.putComponent(ref, type, component);
        }
    }
}
