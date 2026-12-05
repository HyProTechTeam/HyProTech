package HyProTechTeam;

import com.hypixel.hytale.assetstore.AssetExtraInfo;
import com.hypixel.hytale.assetstore.AssetRegistry;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.codec.AssetBuilderCodec;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.assetstore.map.JsonAssetWithMap;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.hypixel.hytale.codec.codecs.map.MapCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MachineUpgradeAsset implements JsonAssetWithMap<String, DefaultAssetMap<String, MachineUpgradeAsset>> {

    public static final class ItemAmount {
        public static final BuilderCodec<ItemAmount> CODEC =
                BuilderCodec.builder(ItemAmount.class, ItemAmount::new)
                        .append(new KeyedCodec<>("ItemId", new StringCodec()),
                                (entry, val) -> entry.itemId = val,
                                entry -> entry.itemId)
                        .add()
                        .append(new KeyedCodec<>("Quantity", new IntegerCodec()),
                                (entry, val) -> entry.quantity = val != null ? val : 1,
                                entry -> entry.quantity)
                        .add()
                        .build();

        private String itemId;
        private int quantity = 1;

        public ItemAmount() {
        }

        public ItemAmount(String itemId, int quantity) {
            this.itemId = itemId;
            this.quantity = quantity;
        }

        public String getItemId() {
            return itemId;
        }

        public int getQuantity() {
            return quantity;
        }
    }

    public static final class TierData {
        private static final ArrayCodec<ItemAmount> ITEM_ARRAY_CODEC =
                new ArrayCodec<>(ItemAmount.CODEC, ItemAmount[]::new);

        public static final BuilderCodec<TierData> CODEC =
                BuilderCodec.builder(TierData.class, TierData::new)
                        .append(new KeyedCodec<>("Requirements", ITEM_ARRAY_CODEC),
                                (tier, val) -> tier.requirements = val != null ? List.of(val) : List.of(),
                                tier -> tier.requirements.toArray(new ItemAmount[0]))
                        .add()
                        .append(new KeyedCodec<>("Refunds", ITEM_ARRAY_CODEC),
                                (tier, val) -> tier.refunds = val != null ? List.of(val) : List.of(),
                                tier -> tier.refunds.toArray(new ItemAmount[0]))
                        .add()
                        .build();

        private List<ItemAmount> requirements = List.of();
        private List<ItemAmount> refunds = List.of();

        public TierData() {
        }

        public List<ItemAmount> getRequirements() {
            return requirements;
        }

        public List<ItemAmount> getRefunds() {
            return refunds;
        }
    }

    public static final class TransitionPlan {
        private final MachineUpgradeAsset asset;
        private final int currentTier;
        private final int targetTier;
        private final int count;
        private final String targetBlockId;
        private final List<ItemAmount> items;
        private final boolean upgrade;

        private TransitionPlan(
                MachineUpgradeAsset asset,
                int currentTier,
                int targetTier,
                int count,
                String targetBlockId,
                List<ItemAmount> items,
                boolean upgrade) {
            this.asset = asset;
            this.currentTier = currentTier;
            this.targetTier = targetTier;
            this.count = Math.max(1, count);
            this.targetBlockId = targetBlockId;
            this.items = items;
            this.upgrade = upgrade;
        }

        public MachineUpgradeAsset getAsset() {
            return asset;
        }

        public int getCurrentTier() {
            return currentTier;
        }

        public int getTargetTier() {
            return targetTier;
        }

        public int getCount() {
            return count;
        }

        public String getTargetBlockId() {
            return targetBlockId;
        }

        public List<ItemAmount> getItems() {
            return items;
        }

        public boolean isUpgrade() {
            return upgrade;
        }
    }

    private static final MapCodec<TierData, Map<String, TierData>> TIERS_MAP_CODEC =
            new MapCodec<>(TierData.CODEC, HashMap::new);

    public static final AssetBuilderCodec<String, MachineUpgradeAsset> CODEC =
            AssetBuilderCodec.builder(
                            MachineUpgradeAsset.class,
                            MachineUpgradeAsset::new,
                            Codec.STRING,
                            (asset, id) -> asset.id = id,
                            asset -> asset.id,
                            (asset, data) -> asset.extraData = data,
                            asset -> asset.extraData)
                    .append(new KeyedCodec<>("BaseBlockId", new StringCodec()),
                            (asset, val) -> asset.baseBlockId = val,
                            asset -> asset.baseBlockId)
                    .add()
                    .append(new KeyedCodec<>("TierPrefix", new StringCodec()),
                            (asset, val) -> asset.tierPrefix = (val == null || val.isEmpty()) ? "_T" : val,
                            asset -> asset.tierPrefix)
                    .add()
                    .append(new KeyedCodec<>("MaxAllowedTier", new IntegerCodec()),
                            (asset, val) -> asset.maxAllowedTier = val != null ? val : 0,
                            asset -> asset.maxAllowedTier)
                    .add()
                    .append(new KeyedCodec<>("Tiers", TIERS_MAP_CODEC),
                            (asset, val) -> asset.parseTiersMap(val),
                            asset -> asset.serializeTiersMap())
                    .add()
                    .build();

    private static AssetStore<String, MachineUpgradeAsset, DefaultAssetMap<String, MachineUpgradeAsset>> ASSET_STORE;

    private String id;
    private AssetExtraInfo.Data extraData;
    private String baseBlockId;
    private String tierPrefix = "_T";
    private int maxAllowedTier;
    private Map<Integer, TierData> tiers = Collections.emptyMap();

    public MachineUpgradeAsset() {
    }

    public static AssetStore<String, MachineUpgradeAsset, DefaultAssetMap<String, MachineUpgradeAsset>> getAssetStore() {
        if (ASSET_STORE == null) {
            ASSET_STORE = AssetRegistry.getAssetStore(MachineUpgradeAsset.class);
        }
        return ASSET_STORE;
    }

    public static DefaultAssetMap<String, MachineUpgradeAsset> getAssetMap() {
        AssetStore<String, MachineUpgradeAsset, DefaultAssetMap<String, MachineUpgradeAsset>> store = getAssetStore();
        return store == null ? null : store.getAssetMap();
    }

    public static MachineUpgradeAsset findByBaseBlockId(String baseBlockId) {
        String cleanId = extractCleanBlockId(baseBlockId);
        if (cleanId == null || cleanId.isEmpty()) {
            return null;
        }
        DefaultAssetMap<String, MachineUpgradeAsset> map = getAssetMap();
        if (map == null) {
            return null;
        }
        for (MachineUpgradeAsset asset : map.getAssetMap().values()) {
            if (asset != null && cleanId.equalsIgnoreCase(asset.baseBlockId)) {
                return asset;
            }
        }
        return null;
    }

    public static MachineUpgradeAsset findForBlockId(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return null;
        }
        DefaultAssetMap<String, MachineUpgradeAsset> map = getAssetMap();
        if (map == null) {
            return null;
        }
        for (MachineUpgradeAsset asset : map.getAssetMap().values()) {
            if (asset != null && asset.matchesBlockId(blockId)) {
                return asset;
            }
        }
        return null;
    }

    public static TransitionPlan planUpgrade(World world, Vector3i pos, int count) {
        String currentBlockId = resolveLoadedBlockId(world, pos);
        return planUpgrade(currentBlockId, count);
    }

    public static TransitionPlan planUpgrade(String currentBlockId, int count) {
        MachineUpgradeAsset asset = findForBlockId(currentBlockId);
        if (asset == null) {
            return null;
        }
        int currentTier = asset.resolveTierFromBlockId(currentBlockId);
        return asset.planUpgradeFromTier(currentTier, count);
    }

    public static TransitionPlan planDowngrade(World world, Vector3i pos, int count) {
        String currentBlockId = resolveLoadedBlockId(world, pos);
        return planDowngrade(currentBlockId, count);
    }

    public static TransitionPlan planDowngrade(String currentBlockId, int count) {
        MachineUpgradeAsset asset = findForBlockId(currentBlockId);
        if (asset == null) {
            return null;
        }
        int currentTier = asset.resolveTierFromBlockId(currentBlockId);
        return asset.planDowngradeFromTier(currentTier, count);
    }

    // Hytale Server API 0.7.5: explicit chunk-loaded check via ChunkUtil + BlockAccessor.loaded
    // instead of legacy BlockAccessor.blockTypeAt(world, x, y, z)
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

    public TransitionPlan planUpgradeFromTier(int currentTier, int count) {
        if (currentTier < 0) {
            return null;
        }
        int targetTier = currentTier + 1;
        if (!canUpgradeTo(targetTier)) {
            return null;
        }
        String targetBlockId = resolveBlockIdForTier(targetTier);
        if (targetBlockId == null || targetBlockId.isEmpty()) {
            return null;
        }
        if (BlockType.getAssetMap().getIndex(targetBlockId) == Integer.MIN_VALUE) {
            return null;
        }
        int safeCount = Math.max(1, count);
        List<ItemAmount> reqs = getUpgradeRequirements(targetTier, safeCount);
        return new TransitionPlan(this, currentTier, targetTier, safeCount, targetBlockId, reqs, true);
    }

    public TransitionPlan planDowngradeFromTier(int currentTier, int count) {
        if (!canDowngradeFrom(currentTier)) {
            return null;
        }
        int targetTier = currentTier - 1;
        String targetBlockId = resolveBlockIdForTier(targetTier);
        if (targetBlockId == null || targetBlockId.isEmpty()) {
            return null;
        }
        if (BlockType.getAssetMap().getIndex(targetBlockId) == Integer.MIN_VALUE) {
            return null;
        }
        int safeCount = Math.max(1, count);
        List<ItemAmount> refunds = getDowngradeRefunds(currentTier, safeCount);
        return new TransitionPlan(this, currentTier, targetTier, safeCount, targetBlockId, refunds, false);
    }

    @Override
    public String getId() {
        return id;
    }

    public String getBaseBlockId() {
        return baseBlockId;
    }

    public String getTierPrefix() {
        return tierPrefix;
    }

    public int getMaxAllowedTier() {
        return maxAllowedTier;
    }

    public Map<Integer, TierData> getTiers() {
        return tiers;
    }

    public boolean matchesBlockId(String blockId) {
        return resolveTierFromBlockId(blockId) >= 0;
    }

    public static String extractCleanBlockId(String rawBlockId) {
        if (rawBlockId == null || rawBlockId.isEmpty()) {
            return null;
        }
        String s = rawBlockId;
        if (s.charAt(0) == '*') {
            s = s.substring(1);
        }
        int stateDefIdx = s.indexOf("_State_Definitions_");
        if (stateDefIdx > 0) {
            s = s.substring(0, stateDefIdx);
        }
        int starIdx = s.indexOf('*');
        if (starIdx > 0) {
            s = s.substring(0, starIdx);
        }
        return s;
    }

    public int resolveTierFromBlockId(String blockId) {
        String cleanId = extractCleanBlockId(blockId);
        if (cleanId == null || baseBlockId == null) {
            return -1;
        }
        if (cleanId.equalsIgnoreCase(baseBlockId)) {
            return 0;
        }
        String fullPrefix = baseBlockId + tierPrefix;
        if (!cleanId.regionMatches(true, 0, fullPrefix, 0, fullPrefix.length())) {
            return -1;
        }
        int i = fullPrefix.length();
        int tier = 0;
        boolean foundDigit = false;
        for (; i < cleanId.length(); i++) {
            char c = cleanId.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            tier = (tier * 10) + (c - '0');
            foundDigit = true;
        }
        if (!foundDigit) {
            return -1;
        }
        if (i < cleanId.length() && Character.isLetterOrDigit(cleanId.charAt(i))) {
            return -1;
        }
        return tier;
    }

    public String resolveBlockIdForTier(int tier) {
        if (tier < 0 || baseBlockId == null) {
            return null;
        }
        if (tier == 0) {
            return baseBlockId;
        }
        return baseBlockId + tierPrefix + tier;
    }

    public TierData getUpgradeTierData(int targetTier) {
        if (targetTier <= 0 || targetTier > maxAllowedTier) {
            return null;
        }
        return tiers.get(targetTier);
    }

    public TierData getDowngradeTierData(int currentTier) {
        if (currentTier <= 0) {
            return null;
        }
        return tiers.get(currentTier);
    }

    public boolean canUpgradeTo(int targetTier) {
        return targetTier > 0 && targetTier <= maxAllowedTier && tiers.containsKey(targetTier);
    }

    public boolean canDowngradeFrom(int currentTier) {
        return currentTier > 0 && tiers.containsKey(currentTier);
    }

    public List<ItemAmount> getUpgradeRequirements(int targetTier, int count) {
        TierData data = getUpgradeTierData(targetTier);
        if (data == null || data.requirements.isEmpty()) {
            return List.of();
        }
        return scaleItems(data.requirements, count);
    }

    public List<ItemAmount> getDowngradeRefunds(int currentTier, int count) {
        TierData data = getDowngradeTierData(currentTier);
        if (data == null || data.refunds.isEmpty()) {
            return List.of();
        }
        return scaleItems(data.refunds, count);
    }

    private static List<ItemAmount> scaleItems(List<ItemAmount> base, int count) {
        int safeCount = Math.max(1, count);
        if (safeCount == 1) {
            return base;
        }
        List<ItemAmount> scaled = new ArrayList<>(base.size());
        for (ItemAmount item : base) {
            if (item == null || item.itemId == null || item.itemId.isEmpty() || item.quantity <= 0) {
                continue;
            }
            long total = (long) item.quantity * safeCount;
            int clamped = total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;
            scaled.add(new ItemAmount(item.itemId, clamped));
        }
        return scaled;
    }

    private void parseTiersMap(Map<String, TierData> raw) {
        if (raw == null || raw.isEmpty()) {
            this.tiers = Collections.emptyMap();
            return;
        }
        Map<Integer, TierData> parsed = new HashMap<>(raw.size());
        for (Map.Entry<String, TierData> entry : raw.entrySet()) {
            try {
                int tierNum = Integer.parseInt(entry.getKey());
                if (tierNum > 0 && entry.getValue() != null) {
                    parsed.put(tierNum, entry.getValue());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        this.tiers = Collections.unmodifiableMap(parsed);
    }

    private Map<String, TierData> serializeTiersMap() {
        Map<String, TierData> out = new HashMap<>(tiers.size());
        for (Map.Entry<Integer, TierData> entry : tiers.entrySet()) {
            out.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return out;
    }
}
