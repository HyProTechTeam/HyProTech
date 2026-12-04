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
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.math.vector.Vector3i;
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
        private final String targetBlockId;
        private final List<ItemAmount> items;
        private final boolean upgrade;

        private TransitionPlan(
                MachineUpgradeAsset asset,
                int currentTier,
                int targetTier,
                String targetBlockId,
                List<ItemAmount> items,
                boolean upgrade) {
            this.asset = asset;
            this.currentTier = currentTier;
            this.targetTier = targetTier;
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
        return getAssetStore().getAssetMap();
    }

    public static MachineUpgradeAsset findByBaseBlockId(String baseBlockId) {
        if (baseBlockId == null || baseBlockId.isEmpty()) {
            return null;
        }
        DefaultAssetMap<String, MachineUpgradeAsset> map = getAssetMap();
        if (map == null) {
            return null;
        }
        for (MachineUpgradeAsset asset : map.getAssetMap().values()) {
            if (asset != null && baseBlockId.equalsIgnoreCase(asset.baseBlockId)) {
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

    /**
     * Evaluates whether a block in the world can upgrade to the next tier.
     * Returns null if upgrade is impossible (unknown block, max tier reached, missing tier data or missing target BlockType).
     */
    public static TransitionPlan planUpgrade(World world, Vector3i pos, int count) {
        if (world == null || pos == null) {
            return null;
        }
        BlockType blockType = BlockAccessor.blockTypeAt(world, pos.getX(), pos.getY(), pos.getZ());
        String currentBlockId = blockType == null ? null : blockType.getId();
        return planUpgrade(currentBlockId, count);
    }

    public static TransitionPlan planUpgrade(String currentBlockId, int count) {
        MachineUpgradeAsset asset = findForBlockId(currentBlockId);
        if (asset == null) {
            return null;
        }
        int currentTier = asset.resolveTierFromBlockId(currentBlockId);
        if (currentTier < 0) {
            return null;
        }
        int targetTier = currentTier + 1;
        if (!asset.canUpgradeTo(targetTier)) {
            return null;
        }
        String rawTargetId = asset.resolveBlockIdForTier(targetTier);
        if (rawTargetId == null || rawTargetId.isEmpty()) {
            return null;
        }
        String resolvedTargetId = TieredIdUtil.applyNamespace(currentBlockId, asset.baseBlockId, rawTargetId);
        if (BlockType.getAssetMap().getIndex(resolvedTargetId) == Integer.MIN_VALUE) {
            return null;
        }
        List<ItemAmount> reqs = asset.getUpgradeRequirements(targetTier, count);
        return new TransitionPlan(asset, currentTier, targetTier, resolvedTargetId, reqs, true);
    }

    /**
     * Evaluates whether a block in the world can downgrade to the previous tier.
     * Returns null if downgrade is impossible (already base tier 0, unknown block, or missing target BlockType).
     */
    public static TransitionPlan planDowngrade(World world, Vector3i pos, int count) {
        if (world == null || pos == null) {
            return null;
        }
        BlockType blockType = BlockAccessor.blockTypeAt(world, pos.getX(), pos.getY(), pos.getZ());
        String currentBlockId = blockType == null ? null : blockType.getId();
        return planDowngrade(currentBlockId, count);
    }

    public static TransitionPlan planDowngrade(String currentBlockId, int count) {
        MachineUpgradeAsset asset = findForBlockId(currentBlockId);
        if (asset == null) {
            return null;
        }
        int currentTier = asset.resolveTierFromBlockId(currentBlockId);
        if (!asset.canDowngradeFrom(currentTier)) {
            return null;
        }
        int targetTier = currentTier - 1;
        String rawTargetId = asset.resolveBlockIdForTier(targetTier);
        if (rawTargetId == null || rawTargetId.isEmpty()) {
            return null;
        }
        String resolvedTargetId = TieredIdUtil.applyNamespace(currentBlockId, asset.baseBlockId, rawTargetId);
        if (BlockType.getAssetMap().getIndex(resolvedTargetId) == Integer.MIN_VALUE) {
            return null;
        }
        List<ItemAmount> refunds = asset.getDowngradeRefunds(currentTier, count);
        return new TransitionPlan(asset, currentTier, targetTier, resolvedTargetId, refunds, false);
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

    public boolean matchesBlockId(String blockId) {
        return resolveTierFromBlockId(blockId) >= 0;
    }

    public int resolveTierFromBlockId(String blockId) {
        if (blockId == null || baseBlockId == null) {
            return -1;
        }
        String normalized = TieredIdUtil.stripNamespace(blockId, baseBlockId);
        if (normalized == null) {
            return -1;
        }
        if (normalized.equalsIgnoreCase(baseBlockId)) {
            return 0;
        }
        if (normalized.regionMatches(true, 0, baseBlockId, 0, baseBlockId.length())) {
            char nextChar = normalized.charAt(baseBlockId.length());
            if (!Character.isLetterOrDigit(nextChar)
                    && !normalized.regionMatches(true, baseBlockId.length(), tierPrefix, 0, tierPrefix.length())) {
                return 0;
            }
        }
        String fullPrefix = baseBlockId + tierPrefix;
        if (!normalized.regionMatches(true, 0, fullPrefix, 0, fullPrefix.length())) {
            return -1;
        }
        int i = fullPrefix.length();
        int tier = 0;
        boolean foundDigit = false;
        for (; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            tier = (tier * 10) + (c - '0');
            foundDigit = true;
        }
        if (!foundDigit) {
            return -1;
        }
        if (i < normalized.length() && Character.isLetterOrDigit(normalized.charAt(i))) {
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
