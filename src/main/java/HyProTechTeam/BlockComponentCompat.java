package HyProTechTeam;

import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.chunk.WorldChunk;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;

/**
 * 0.8.x compatibility wrapper for per-block components.
 *
 * <p>Hytale replaced the chunk-wide, {@code int}-keyed {@code BlockComponentChunk} store and the
 * deprecated {@code ChunkColumn} component with per-section {@link BlockComponentSection}s indexed
 * directly through {@link ChunkStore#getChunkSectionReference(int, int, int)}.</p>
 */
public final class BlockComponentCompat {

    private static final int MIN_SECTION_Y = ChunkUtil.MIN_Y >> ChunkUtil.BITS;
    private static final int MAX_SECTION_Y = (ChunkUtil.HEIGHT - 1) >> ChunkUtil.BITS;

    private BlockComponentCompat() {
    }

    /** Read-only copy of the block's component holder, or {@code null} when the block has none. */
    public static Holder<ChunkStore> holder(World world, int x, int y, int z) {
        return world == null ? null : holder(world.getChunkStore(), x, y, z);
    }

    /** {@link #holder(World, int, int, int)} for callers that already hold the {@link ChunkStore}. */
    public static Holder<ChunkStore> holder(ChunkStore chunkStore, int x, int y, int z) {
        if (chunkStore == null || y < ChunkUtil.MIN_Y || y >= ChunkUtil.HEIGHT) {
            return null;
        }
        try {
            return new SectionReader(chunkStore).getBlockComponentHolder(x, y, z);
        } catch (IllegalStateException ex) {
            return null;
        }
    }

    /** Reads a component attached to the given block, or {@code null}. */
    public static <T extends Component<ChunkStore>> T get(
            World world, int x, int y, int z, ComponentType<ChunkStore, T> type) {
        return get(world == null ? null : world.getChunkStore(), x, y, z, type);
    }

    /** {@link #get(World, int, int, int, ComponentType)} for callers holding a {@link ChunkStore}. */
    public static <T extends Component<ChunkStore>> T get(
            ChunkStore chunkStore, int x, int y, int z, ComponentType<ChunkStore, T> type) {
        if (type == null) {
            return null;
        }
        Holder<ChunkStore> holder = holder(chunkStore, x, y, z);
        return holder == null ? null : holder.getComponent(type);
    }

    /** Stores (adds or replaces) a component on the given block and marks it for saving. */
    public static <T extends Component<ChunkStore>> void put(
            World world, int x, int y, int z, ComponentType<ChunkStore, T> type, T value) {
        if (world == null || type == null || value == null) {
            return;
        }
        BlockComponentSection section = section(world, x, y, z);
        if (section == null) {
            return;
        }
        int index = ChunkUtil.indexBlock(x, y, z);
        Ref<ChunkStore> blockRef = section.getBlockReference(index);
        Store<ChunkStore> store = world.getChunkStore().getStore();
        if (blockRef != null && store != null && blockRef.isValid()) {
            try {
                store.putComponent(blockRef, type, value);
                section.markBlockNeedsSaving(index);
                return;
            } catch (IllegalStateException ignored) {
                // Reference went stale; fall through to the holder path.
            }
        }
        Holder<ChunkStore> holder = section.getBlockHolder(index);
        if (holder == null) {
            holder = ChunkStore.REGISTRY.newHolder();
            holder.putComponent(type, value);
            section.addBlockHolder(index, holder);
        } else {
            holder.putComponent(type, value);
        }
        section.markBlockNeedsSaving(index);
    }

    /** Removes a component from the given block, returning {@code true} when one was present. */
    public static <T extends Component<ChunkStore>> boolean remove(
            World world, int x, int y, int z, ComponentType<ChunkStore, T> type) {
        if (world == null || type == null) {
            return false;
        }
        BlockComponentSection section = section(world, x, y, z);
        if (section == null) {
            return false;
        }
        int index = ChunkUtil.indexBlock(x, y, z);
        boolean removed = false;
        Ref<ChunkStore> blockRef = section.getBlockReference(index);
        Store<ChunkStore> store = world.getChunkStore().getStore();
        if (blockRef != null && store != null && blockRef.isValid()) {
            try {
                removed = store.removeComponentIfExists(blockRef, type);
            } catch (IllegalStateException ignored) {
                // Reference went stale; the holder path below still clears any stored copy.
            }
        }
        Holder<ChunkStore> holder = section.getBlockHolder(index);
        if (holder != null) {
            removed = holder.tryRemoveComponent(type) || removed;
        }
        if (removed) {
            section.markBlockNeedsSaving(index);
        }
        return removed;
    }

    /** The block's ECS reference when the engine has it loaded as an entity, else {@code null}. */
    public static Ref<ChunkStore> blockReference(World world, int x, int y, int z) {
        BlockComponentSection section = section(world, x, y, z);
        if (section == null) {
            return null;
        }
        int index = ChunkUtil.indexBlock(x, y, z);
        Ref<ChunkStore> blockRef = section.getBlockReference(index);
        return blockRef != null && blockRef.isValid() ? blockRef : null;
    }

    /** Marks the block's stored components as needing to be persisted. */
    public static void markDirty(World world, int x, int y, int z) {
        BlockComponentSection section = section(world, x, y, z);
        if (section != null) {
            section.markBlockNeedsSaving(ChunkUtil.indexBlock(x, y, z));
        }
    }

    /** Finds the world position of the block owning the given block-entity reference. */
    public static Vector3i findBlockPosition(World world, Ref<ChunkStore> blockRef) {
        if (world == null || blockRef == null || !blockRef.isValid()) {
            return null;
        }
        ChunkStore chunkStore = world.getChunkStore();
        if (chunkStore == null) {
            return null;
        }
        Store<ChunkStore> store = chunkStore.getStore();
        if (store == null) {
            return null;
        }
        int targetIndex = blockRef.getIndex();
        for (long chunkIndex : chunkStore.getChunkIndexes()) {
            Ref<ChunkStore> chunkRef = chunkStore.getChunkReference(chunkIndex);
            if (chunkRef == null || !chunkRef.isValid()) {
                continue;
            }
            int chunkX = ChunkUtil.xOfChunkIndex(chunkIndex);
            int chunkZ = ChunkUtil.zOfChunkIndex(chunkIndex);
            Vector3i[] found = new Vector3i[1];
            forEachBlock(store, chunkRef, (blockIndex, holder, ref) -> {
                if (found[0] != null || ref == null || ref.getIndex() != targetIndex) {
                    return;
                }
                found[0] = new Vector3i(
                        ChunkUtil.worldCoordFromLocalCoord(chunkX, localX(blockIndex)),
                        localY(blockIndex),
                        ChunkUtil.worldCoordFromLocalCoord(chunkZ, localZ(blockIndex)));
            });
            if (found[0] != null) {
                return found[0];
            }
        }
        return null;
    }

    /** The {@link BlockComponentSection} holding the given block, or {@code null}. */
    private static BlockComponentSection section(World world, int x, int y, int z) {
        if (world == null || y < ChunkUtil.MIN_Y || y >= ChunkUtil.HEIGHT) {
            return null;
        }
        ChunkStore chunkStore = world.getChunkStore();
        if (chunkStore == null) {
            return null;
        }
        Store<ChunkStore> store = chunkStore.getStore();
        if (store == null) {
            return null;
        }
        Ref<ChunkStore> sectionRef = new SectionReader(chunkStore).sectionAt(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) {
            return null;
        }
        return store.getComponent(sectionRef, BlockComponentSection.getComponentType());
    }

    // ---------------------------------------------------- column index helpers

    private static final int COLUMN_BITS = 10;

    public static int index(int localX, int worldY, int localZ) {
        return (worldY << COLUMN_BITS) | ((localZ & ChunkUtil.SIZE_MASK) << ChunkUtil.BITS)
                | (localX & ChunkUtil.SIZE_MASK);
    }

    public static int localX(int blockIndex) {
        return blockIndex & ChunkUtil.SIZE_MASK;
    }

    public static int localY(int blockIndex) {
        return blockIndex >>> COLUMN_BITS;
    }

    public static int localZ(int blockIndex) {
        return (blockIndex >>> ChunkUtil.BITS) & ChunkUtil.SIZE_MASK;
    }

    private static int sectionIndex(int blockIndex) {
        return ChunkUtil.indexBlock(localX(blockIndex), localY(blockIndex), localZ(blockIndex));
    }

    private static int sectionY(int blockIndex) {
        return localY(blockIndex) >> ChunkUtil.BITS;
    }

    // ------------------------------------------------------- chunk enumeration

    /** Visitor used by {@link #forEachBlock}; exactly one of {@code holder}/{@code ref} is set. */
    public interface BlockVisitor {
        void visit(int blockIndex, Holder<ChunkStore> holder, Ref<ChunkStore> ref);
    }

    /**
     * Enumerates the blocks that have components in one loaded chunk column by walking all
     * vertical sections directly through {@link ChunkStore#getChunkSectionReference(int, int, int)}.
     */
    public static void forEachBlock(
            Store<ChunkStore> store, Ref<ChunkStore> chunkRef, BlockVisitor visitor) {
        if (store == null || chunkRef == null || !chunkRef.isValid() || visitor == null) {
            return;
        }
        ChunkStore chunkStore = store.getExternalData();
        if (chunkStore == null) {
            return;
        }
        WorldChunk worldChunk = store.getComponent(chunkRef, WorldChunk.getComponentType());
        if (worldChunk == null) {
            return;
        }
        int chunkX = worldChunk.getX();
        int chunkZ = worldChunk.getZ();

        for (int sectionY = MIN_SECTION_Y; sectionY <= MAX_SECTION_Y; sectionY++) {
            Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReference(chunkX, sectionY, chunkZ);
            if (sectionRef == null || !sectionRef.isValid()) {
                continue;
            }
            BlockComponentSection section =
                    store.getComponent(sectionRef, BlockComponentSection.getComponentType());
            if (section == null) {
                continue;
            }
            ChunkSection chunkSection = store.getComponent(sectionRef, ChunkSection.getComponentType());
            int baseSectionY = chunkSection != null ? chunkSection.getY() : sectionY;

            Short2ObjectMap<Holder<ChunkStore>> holders = section.getBlockHolders();
            if (holders != null && !holders.isEmpty()) {
                int holderCount = holders.size();
                short[] keys = new short[holderCount];
                Holder<ChunkStore>[] values = new Holder[holderCount];
                int index = 0;
                for (Short2ObjectMap.Entry<Holder<ChunkStore>> entry : holders.short2ObjectEntrySet()) {
                    keys[index] = entry.getShortKey();
                    values[index] = entry.getValue();
                    index++;
                }
                for (int i = 0; i < index; i++) {
                    visitor.visit(absoluteIndex(baseSectionY, keys[i]), values[i], null);
                }
            }

            Short2ObjectMap<Ref<ChunkStore>> references = section.takeBlockReferences();
            if (references == null) {
                continue;
            }
            try {
                for (Short2ObjectMap.Entry<Ref<ChunkStore>> entry : references.short2ObjectEntrySet()) {
                    Ref<ChunkStore> blockRef = entry.getValue();
                    if (blockRef != null && blockRef.isValid()) {
                        section.loadBlockReference(entry.getShortKey(), blockRef);
                    }
                }
                for (Short2ObjectMap.Entry<Ref<ChunkStore>> entry : references.short2ObjectEntrySet()) {
                    visitor.visit(absoluteIndex(baseSectionY, entry.getShortKey()), null, entry.getValue());
                }
            } finally {
                for (Short2ObjectMap.Entry<Ref<ChunkStore>> entry : references.short2ObjectEntrySet()) {
                    Ref<ChunkStore> blockRef = entry.getValue();
                    if (blockRef != null && blockRef.isValid()
                            && section.getBlockReference(entry.getShortKey()) == null) {
                        section.loadBlockReference(entry.getShortKey(), blockRef);
                    }
                }
            }
        }
    }

    private static int absoluteIndex(int sectionY, short sectionBlockIndex) {
        int localX = sectionBlockIndex & ChunkUtil.SIZE_MASK;
        int localZ = (sectionBlockIndex >>> ChunkUtil.BITS) & ChunkUtil.SIZE_MASK;
        int localY = (sectionBlockIndex >>> COLUMN_BITS) & ChunkUtil.SIZE_MASK;
        int worldY = sectionY * ChunkUtil.SIZE + localY;
        return index(localX, worldY, localZ);
    }

    /**
     * Removes block references whose entity has become invalid (the block entity was unloaded or
     * removed while the section kept the reference), returning the number of cleaned entries.
     */
    public static int removeInvalidReferences(World world, long chunkIndex) {
        if (world == null) {
            return 0;
        }
        ChunkStore chunkStore = world.getChunkStore();
        if (chunkStore == null) {
            return 0;
        }
        Store<ChunkStore> store = chunkStore.getStore();
        if (store == null) {
            return 0;
        }
        int chunkX = ChunkUtil.xOfChunkIndex(chunkIndex);
        int chunkZ = ChunkUtil.zOfChunkIndex(chunkIndex);
        int removed = 0;

        for (int sectionY = MIN_SECTION_Y; sectionY <= MAX_SECTION_Y; sectionY++) {
            Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReference(chunkX, sectionY, chunkZ);
            if (sectionRef == null || !sectionRef.isValid()) {
                continue;
            }
            BlockComponentSection section =
                    store.getComponent(sectionRef, BlockComponentSection.getComponentType());
            if (section == null) {
                continue;
            }
            Short2ObjectMap<Ref<ChunkStore>> references = section.takeBlockReferences();
            if (references == null) {
                continue;
            }
            boolean changed = false;
            try {
                for (Short2ObjectMap.Entry<Ref<ChunkStore>> entry : references.short2ObjectEntrySet()) {
                    Ref<ChunkStore> blockRef = entry.getValue();
                    if (blockRef != null && blockRef.isValid()) {
                        section.loadBlockReference(entry.getShortKey(), blockRef);
                    } else {
                        section.tombstoneBlock(entry.getShortKey());
                        removed++;
                        changed = true;
                    }
                }
            } finally {
                for (Short2ObjectMap.Entry<Ref<ChunkStore>> entry : references.short2ObjectEntrySet()) {
                    Ref<ChunkStore> blockRef = entry.getValue();
                    if (blockRef != null && blockRef.isValid()
                            && section.getBlockReference(entry.getShortKey()) == null) {
                        section.loadBlockReference(entry.getShortKey(), blockRef);
                    }
                }
                if (changed) {
                    section.markNeedsSaving();
                }
            }
        }
        return removed;
    }

    // --------------------------------------------------------------- chunk view

    public static final class ChunkView {
        private final World world;
        private final ChunkStore chunkStore;
        private final Store<ChunkStore> store;
        private final Ref<ChunkStore> chunkRef;
        private final int chunkX;
        private final int chunkZ;
        private final long chunkIndex;

        private ChunkView(
                World world,
                ChunkStore chunkStore,
                Ref<ChunkStore> chunkRef,
                int chunkX,
                int chunkZ,
                long chunkIndex) {
            this.world = world;
            this.chunkStore = chunkStore;
            this.store = chunkStore.getStore();
            this.chunkRef = chunkRef;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.chunkIndex = chunkIndex;
        }

        public static ChunkView of(World world, long chunkIndex) {
            if (world == null) {
                return null;
            }
            ChunkStore chunkStore = world.getChunkStore();
            if (chunkStore == null || chunkStore.getStore() == null) {
                return null;
            }
            Ref<ChunkStore> chunkRef = chunkStore.getChunkReference(chunkIndex);
            if (chunkRef == null || !chunkRef.isValid()) {
                return null;
            }
            return new ChunkView(
                    world,
                    chunkStore,
                    chunkRef,
                    ChunkUtil.xOfChunkIndex(chunkIndex),
                    ChunkUtil.zOfChunkIndex(chunkIndex),
                    chunkIndex);
        }

        public static ChunkView of(World world, int chunkX, int chunkZ) {
            return of(world, ChunkUtil.indexChunk(chunkX, chunkZ));
        }

        public World getWorld() {
            return world;
        }

        public int getChunkX() {
            return chunkX;
        }

        public int getChunkZ() {
            return chunkZ;
        }

        public long getChunkIndex() {
            return chunkIndex;
        }

        private BlockComponentSection sectionAt(int sectionY) {
            Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReference(chunkX, sectionY, chunkZ);
            if (sectionRef == null || !sectionRef.isValid()) {
                return null;
            }
            return store.getComponent(sectionRef, BlockComponentSection.getComponentType());
        }

        private BlockComponentSection sectionFor(int blockIndex) {
            int worldY = localY(blockIndex);
            if (worldY < ChunkUtil.MIN_Y || worldY >= ChunkUtil.HEIGHT) {
                return null;
            }
            return sectionAt(sectionY(blockIndex));
        }

        public <T extends Component<ChunkStore>> T getComponent(
                int blockIndex, ComponentType<ChunkStore, T> type) {
            if (type == null) {
                return null;
            }
            BlockComponentSection section = sectionFor(blockIndex);
            if (section == null) {
                return null;
            }
            int sectionIndex = sectionIndex(blockIndex);
            Ref<ChunkStore> blockRef = section.getBlockReference(sectionIndex);
            if (blockRef != null) {
                return blockRef.isValid() ? store.getComponent(blockRef, type) : null;
            }
            Holder<ChunkStore> holder = section.getBlockHolder(sectionIndex);
            return holder == null ? null : holder.getComponent(type);
        }

        public Holder<ChunkStore> getEntityHolder(int blockIndex) {
            BlockComponentSection section = sectionFor(blockIndex);
            return section == null ? null : section.getBlockHolder(sectionIndex(blockIndex));
        }

        public Ref<ChunkStore> getEntityReference(int blockIndex) {
            BlockComponentSection section = sectionFor(blockIndex);
            return section == null ? null : section.getBlockReference(sectionIndex(blockIndex));
        }

        public void removeEntityReference(int blockIndex, Ref<ChunkStore> ref) {
            BlockComponentSection section = sectionFor(blockIndex);
            if (section != null && ref != null) {
                section.removeBlockReference(sectionIndex(blockIndex), ref);
            }
        }

        public void storeEntityHolder(int blockIndex, Holder<ChunkStore> holder) {
            BlockComponentSection section = sectionFor(blockIndex);
            if (section != null && holder != null) {
                int index = sectionIndex(blockIndex);
                section.storeBlockHolder(index, holder);
                section.markBlockNeedsSaving(index);
            }
        }

        public Holder<ChunkStore> removeEntityHolder(int blockIndex) {
            BlockComponentSection section = sectionFor(blockIndex);
            return section == null ? null : section.removeBlockHolder(sectionIndex(blockIndex));
        }

        public void addEntityReference(int blockIndex, Ref<ChunkStore> ref) {
            BlockComponentSection section = sectionFor(blockIndex);
            if (section != null && ref != null) {
                section.addBlockReference(sectionIndex(blockIndex), ref);
            }
        }

        public <T extends Component<ChunkStore>> boolean putComponent(
                int blockIndex, ComponentType<ChunkStore, T> type, T value) {
            if (type == null || value == null) {
                return false;
            }
            BlockComponentSection section = sectionFor(blockIndex);
            if (section == null) {
                return false;
            }
            int index = sectionIndex(blockIndex);
            Ref<ChunkStore> blockRef = section.getBlockReference(index);
            if (blockRef != null) {
                if (!blockRef.isValid()) {
                    section.removeBlockReference(index, blockRef);
                } else {
                    store.putComponent(blockRef, type, value);
                    section.markBlockNeedsSaving(index);
                    return true;
                }
            }
            Holder<ChunkStore> holder = section.getBlockHolder(index);
            if (holder == null) {
                holder = ChunkStore.REGISTRY.newHolder();
                holder.putComponent(type, value);
                section.addBlockHolder(index, holder);
            } else {
                holder.putComponent(type, value);
                section.markBlockNeedsSaving(index);
            }
            return true;
        }

        public boolean removeAllBlockComponents(int blockIndex) {
            BlockComponentSection section = sectionFor(blockIndex);
            if (section == null) {
                return false;
            }
            int index = sectionIndex(blockIndex);
            boolean changed = false;
            Ref<ChunkStore> blockRef = section.getBlockReference(index);
            if (blockRef != null) {
                section.removeBlockReference(index, blockRef);
                changed = true;
            }
            if (section.getBlockHolder(index) != null) {
                section.removeBlockHolder(index);
                changed = true;
            }
            return changed;
        }

        public void markNeedsSaving(int blockIndex) {
            BlockComponentSection section = sectionFor(blockIndex);
            if (section != null) {
                section.markBlockNeedsSaving(sectionIndex(blockIndex));
            }
        }

        public void markNeedsSaving() {
            for (int sectionY = MIN_SECTION_Y; sectionY <= MAX_SECTION_Y; sectionY++) {
                BlockComponentSection section = sectionAt(sectionY);
                if (section != null) {
                    section.markAllBlocksNeedsSaving();
                }
            }
            WorldChunk worldChunk = store.getComponent(chunkRef, WorldChunk.getComponentType());
            if (worldChunk != null) {
                worldChunk.markNeedsSaving();
            }
        }
    }
}