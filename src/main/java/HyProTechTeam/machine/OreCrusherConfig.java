package HyProTechTeam.machine;

import HyProTechTeam.config.ConfigArrays;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.hypixel.hytale.codec.codecs.array.DoubleArrayCodec;
import com.hypixel.hytale.codec.codecs.array.IntArrayCodec;
import com.hypixel.hytale.codec.codecs.simple.DoubleCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Tier, processing, upgrade, and bonus-drop configuration for the ore crusher. */
public final class OreCrusherConfig {
    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 5;
    public static final int OUTPUT_SLOT_COUNT = 6;
    private static final int TICKS_PER_SECOND = 20;
    private static final int TIER_COUNT = MAX_TIER - MIN_TIER + 1;

    private static final StringCodec STRING_CODEC = new StringCodec();
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final DoubleCodec DOUBLE_CODEC = new DoubleCodec();
    private static final IntArrayCodec INT_ARRAY_CODEC = new IntArrayCodec();
    private static final DoubleArrayCodec DOUBLE_ARRAY_CODEC = new DoubleArrayCodec();
    private static final ArrayCodec<String> STRING_ARRAY_CODEC =
            new ArrayCodec<>(STRING_CODEC, String[]::new);

    private static final String[] DEFAULT_TIER_NAMES = {
            "Basic",
            "Reinforced",
            "Industrial",
            "Advanced",
            "Precision",
            "Quantum"
    };

    private static final int[] DEFAULT_OUTPUT_MULTIPLIER = {
            2,
            3,
            3,
            3,
            3,
            3
    };

    /** Configures an extra item drop and its chance by tier. */
    public static final class BonusDrop {
        private String itemId;
        private int quantity;
        private double baseChance;
        private double perTierChance;

        public static final BuilderCodec<BonusDrop> CODEC =
                BuilderCodec.builder(BonusDrop.class, BonusDrop::new)
                    .append(new KeyedCodec<>("ItemId", STRING_CODEC),
                            (drop, value) -> drop.itemId = normalizeItemId(value),
                            drop -> drop.itemId)
                    .add()
                    .append(new KeyedCodec<>("Quantity", INTEGER_CODEC),
                            (drop, value) -> drop.quantity = normalizeQuantity(value),
                            drop -> drop.quantity)
                    .add()
                    .append(new KeyedCodec<>("BaseChance", DOUBLE_CODEC),
                            (drop, value) -> drop.baseChance = normalizeChance(value),
                            drop -> drop.baseChance)
                    .add()
                    .append(new KeyedCodec<>("PerTierChance", DOUBLE_CODEC),
                            (drop, value) -> drop.perTierChance = normalizeChance(value),
                            drop -> drop.perTierChance)
                    .add()
                    .build();

        /** Creates an empty drop for decoding. */
        public BonusDrop() {
            this("", 0, 0.0, 0.0);
        }

        /** Normalizes the item, quantity, and chance values. */
        public BonusDrop(String itemId, int quantity, double baseChance, double perTierChance) {
            this.itemId = normalizeItemId(itemId);
            this.quantity = normalizeQuantity(quantity);
            this.baseChance = normalizeChance(baseChance);
            this.perTierChance = normalizeChance(perTierChance);
        }

        /** Returns the configured bonus item ID. */
        public String getItemId() {
            return itemId;
        }

        /** Returns the configured bonus item count. */
        public int getQuantity() {
            return quantity;
        }

        /** Adds the per-tier chance and clamps the resulting probability to zero through one. */
        public double getChance(int tier) {
            int safeTier = clampTier(tier);
            double value = baseChance + perTierChance * safeTier;
            if (value < 0.0) {
                return 0.0;
            }
            return Math.min(1.0, value);
        }

        /** Returns the configured base chance. */
        public double getBaseChance() {
            return baseChance;
        }

        /** Returns the configured chance increment per tier. */
        public double getPerTierChance() {
            return perTierChance;
        }
    }

    private static final ArrayCodec<BonusDrop> BONUS_DROP_ARRAY_CODEC =
            ArrayCodec.ofBuilderCodec(BonusDrop.CODEC, BonusDrop[]::new);


    private static final BonusDrop[] DEFAULT_BONUS_DROPS = {
            new BonusDrop("HyProTech_Slag", 1, 0.50, 0.00),
            new BonusDrop("HyProTech_Ore_Chips", 1, 0.10, 0.00),
            new BonusDrop("HyProTech_Powder_Stone", 1, 0.50, 0.00),
            new BonusDrop("HyProTech_Scrap", 1, 0.70, 0.00)
    };
    private static final BonusDrop DEFAULT_POWDER_DROP = new BonusDrop("__ore_powder__", 1, 0.0, 0.20);

    private static String[] tierNames = DEFAULT_TIER_NAMES.clone();
    private static int[] outputMultiplier = DEFAULT_OUTPUT_MULTIPLIER.clone();
    private static BonusDrop[] bonusDrops = copyBonusDrops(DEFAULT_BONUS_DROPS);
    private static BonusDrop powderBonusDrop = DEFAULT_POWDER_DROP;
    private static List<BonusDrop> bonusDropList = toBonusDropList(bonusDrops);

    /** Codec-backed settings initialized with copies of the defaults. */
    public static final class ConfigData {
        public static final BuilderCodec<ConfigData> CODEC =
                BuilderCodec.builder(ConfigData.class, ConfigData::new)
                    .append(new KeyedCodec<>("TierNames", STRING_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.tierNames = value;
                                }
                            },
                            config -> config.tierNames)
                    .add()
                    .append(new KeyedCodec<>("OutputMultiplier", INT_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.outputMultiplier = value;
                                }
                            },
                            config -> config.outputMultiplier)
                    .add()
                    .append(new KeyedCodec<>("BonusDrops", BONUS_DROP_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.bonusDrops = value;
                                }
                            },
                            config -> config.bonusDrops)
                    .add()
                    .append(new KeyedCodec<>("PowderBonusDrop", BonusDrop.CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.powderBonusDrop = value;
                                }
                            },
                            config -> config.powderBonusDrop)
                    .add()
                    .build();

        private String[] tierNames = DEFAULT_TIER_NAMES.clone();
        private int[] outputMultiplier = DEFAULT_OUTPUT_MULTIPLIER.clone();
        private BonusDrop[] bonusDrops = copyBonusDrops(DEFAULT_BONUS_DROPS);
        private BonusDrop powderBonusDrop = DEFAULT_POWDER_DROP;

        public ConfigData() {
        }
    }

    private OreCrusherConfig() {
    }

    /** Merges supplied tier values, processing settings, upgrade costs, and bonus drops. */
    public static void applyConfig(ConfigData data) {
        if (data == null) {
            return;
        }
        tierNames = ConfigArrays.mergeStringArray(data.tierNames, DEFAULT_TIER_NAMES, TIER_COUNT);
        outputMultiplier = ConfigArrays.mergeIntArray(
                data.outputMultiplier,
                DEFAULT_OUTPUT_MULTIPLIER,
                TIER_COUNT,
                1);
        bonusDrops = mergeBonusDrops(data.bonusDrops, DEFAULT_BONUS_DROPS);
        powderBonusDrop = mergePowderDrop(data.powderBonusDrop, DEFAULT_POWDER_DROP);
        bonusDropList = toBonusDropList(bonusDrops);
    }

    /** Restricts a tier to the supported range. */
    public static int clampTier(int tier) {
        if (tier < MIN_TIER) {
            return MIN_TIER;
        }
        if (tier > MAX_TIER) {
            return MAX_TIER;
        }
        return tier;
    }

    /** Reports whether the clamped tier has an upgrade. */
    public static boolean hasNextTier(int tier) {
        return clampTier(tier) < MAX_TIER;
    }

    /** Returns the configured name for a tier. */
    public static String getTierName(int tier) {
        return tierNames[clampTier(tier)];
    }

    /** Returns the configured output multiplier. */
    public static int getOutputMultiplierForTier(int tier) {
        return outputMultiplier[clampTier(tier)];
    }

    /** Looks up bonus drops without a recipe output override. */
    public static List<BonusDrop> getBonusDropsForOre(String oreId) {
        return getBonusDropsForOre(oreId, null);
    }

    /** Returns ore bonus drops and includes the configured powder bonus when a powder ID is resolved. */
    public static List<BonusDrop> getBonusDropsForOre(String oreId, String recipeOutputId) {
        if (oreId == null || oreId.isEmpty()) {
            return Collections.emptyList();
        }
        if (!isOreId(oreId)) {
            return Collections.emptyList();
        }
        String powderId = resolvePowderId(oreId, recipeOutputId);
        if (powderId == null || powderId.isEmpty() || powderBonusDrop == null) {
            return bonusDropList;
        }
        List<BonusDrop> combined = new ArrayList<>(bonusDropList.size() + 1);
        combined.addAll(bonusDropList);
        combined.add(powderBonusDrop);
        return combined;
    }

    /** Returns the configured general bonus-drop list. */
    public static List<BonusDrop> getBonusDropConfig() {
        return bonusDropList;
    }

    /** Returns the configured powder bonus, which may be null. */
    public static BonusDrop getPowderBonusDropConfig() {
        return powderBonusDrop;
    }

    /** Uses a powder recipe output when present, then ore-specific overrides and naming conventions. */
    public static String resolvePowderId(String oreId, String recipeOutputId) {
        if (recipeOutputId != null && recipeOutputId.contains("Powder")) {
            return recipeOutputId;
        }
        if (oreId == null || oreId.isEmpty()) {
            return null;
        }
        String normalized = oreId;
        int colon = normalized.indexOf(':');
        if (colon >= 0 && colon + 1 < normalized.length()) {
            normalized = normalized.substring(colon + 1);
        }
        String base = normalized;
        if (normalized.startsWith("Ore_")) {
            int extra = normalized.indexOf('_', 4);
            if (extra > 4) {
                base = normalized.substring(0, extra);
            }
        }
        String override = resolvePowderOverride(base);
        if (override != null) {
            return override;
        }
        if (base.startsWith("Ore_") && base.length() > 4) {
            return "HyProTech_" + "Powder_" + base.substring(4);
        }
        if (normalized.startsWith("HyProTech_") && normalized.endsWith("_Ore")) {
            return "Powder_" + normalized.substring(0, normalized.length() - 4);
        }
        return null;
    }

    /** Maps selected ore names to their specific powder item IDs. */
    private static String resolvePowderOverride(String oreId) {
        if (oreId == null) {
            return null;
        }
        switch (oreId) {
            case "Ore_Bauxite":
                return "HyProTech_Powder_Aluminum";
            case "Ore_Adamantite":
                return "HyProTech_Powder_Adamantite";
            case "Ore_Cassiterite":
                return "HyProTech_Powder_Tin";
            case "Ore_Chromite":
                return "HyProTech_Powder_Chromium";
            case "Ore_Ilmenite":
                return "HyProTech_Powder_Titanium";
            case "Ore_Manganese":
                return "HyProTech_Powder_Manganese";
            case "Ore_Pentlandite":
                return "HyProTech_Powder_Nickel";
            case "Ore_Quartzite":
                return "HyProTech_Powder_Silicon";
            case "Ore_Scheelite":
                return "HyProTech_Powder_Tungsten";
            case "Ore_Spodumene":
                return "HyProTech_Powder_Lithium";
            case "Ore_Uraninite":
                return "HyProTech_Powder_Uranium";
            case "Ore_Vanadinite":
                return "HyProTech_Powder_Vanadium";
            case "Ore_Prisma":
                return "HyProTech_Powder_Prisma";
            case "Ore_Onyxium":
                return "HyProTech_Powder_Onyxium";
            default:
                return null;
        }
    }

    /** Recognizes the Ore_ prefix or the HyProTech_..._Ore naming form. */
    private static boolean isOreId(String oreId) {
        if (oreId == null || oreId.isEmpty()) {
            return false;
        }
        if (oreId.startsWith("Ore_")) {
            return true;
        }
        return oreId.startsWith("HyProTech_") && oreId.endsWith("_Ore");
    }

    /** Uses sanitized supplied drops, or copies the defaults when the value is null. */
    private static BonusDrop[] mergeBonusDrops(BonusDrop[] value, BonusDrop[] defaults) {
        if (value == null) {
            return copyBonusDrops(defaults);
        }
        return sanitizeBonusDrops(value);
    }

    /** Returns a sanitized copy of the bonus drops. */
    private static BonusDrop[] copyBonusDrops(BonusDrop[] source) {
        if (source == null || source.length == 0) {
            return new BonusDrop[0];
        }
        return sanitizeBonusDrops(source);
    }

    /** Copies valid drops and normalizes their item IDs, counts, and chance values. */
    private static BonusDrop[] sanitizeBonusDrops(BonusDrop[] drops) {
        if (drops == null || drops.length == 0) {
            return new BonusDrop[0];
        }
        List<BonusDrop> cleaned = new ArrayList<>(drops.length);
        for (BonusDrop drop : drops) {
            if (drop == null) {
                continue;
            }
            String itemId = normalizeItemId(drop.itemId);
            int quantity = normalizeQuantity(drop.quantity);
            double baseChance = normalizeChance(drop.baseChance);
            double perTierChance = normalizeChance(drop.perTierChance);
            if (itemId.isEmpty() || quantity <= 0) {
                continue;
            }
            cleaned.add(new BonusDrop(itemId, quantity, baseChance, perTierChance));
        }
        if (cleaned.isEmpty()) {
            return new BonusDrop[0];
        }
        return cleaned.toArray(new BonusDrop[0]);
    }

    /** Sanitizes the supplied powder drop, falling back only when it is null. */
    private static BonusDrop mergePowderDrop(BonusDrop value, BonusDrop fallback) {
        if (value == null) {
            return sanitizeSingleDrop(fallback);
        }
        return sanitizeSingleDrop(value);
    }

    /** Returns a normalized drop or null when its item or quantity is invalid. */
    private static BonusDrop sanitizeSingleDrop(BonusDrop drop) {
        if (drop == null) {
            return null;
        }
        String itemId = normalizeItemId(drop.itemId);
        int quantity = normalizeQuantity(drop.quantity);
        double baseChance = normalizeChance(drop.baseChance);
        double perTierChance = normalizeChance(drop.perTierChance);
        if (itemId.isEmpty() || quantity <= 0) {
            return null;
        }
        return new BonusDrop(itemId, quantity, baseChance, perTierChance);
    }

    /** Exposes the array as an unmodifiable list, or an empty list when absent. */
    private static List<BonusDrop> toBonusDropList(BonusDrop[] drops) {
        if (drops == null || drops.length == 0) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(Arrays.asList(drops));
    }

    /** Trims IDs and converts null or whitespace-only values to an empty string. */
    private static String normalizeItemId(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? "" : trimmed;
    }

    /** Treats a missing decoded quantity as zero. */
    private static int normalizeQuantity(Integer value) {
        if (value == null) {
            return 0;
        }
        return normalizeQuantity(value.intValue());
    }

    /** Clamps quantities to zero or above. */
    private static int normalizeQuantity(int value) {
        return Math.max(0, value);
    }

    /** Treats a missing decoded chance as zero. */
    private static double normalizeChance(Double value) {
        if (value == null) {
            return 0.0;
        }
        return normalizeChance(value.doubleValue());
    }

    /** Replaces non-finite chance values with zero. */
    private static double normalizeChance(double value) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return value;
    }
}
