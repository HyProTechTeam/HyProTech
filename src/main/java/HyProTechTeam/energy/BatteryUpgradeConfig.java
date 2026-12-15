package HyProTechTeam.energy;

import HyProTechTeam.config.ConfigArrays;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.hypixel.hytale.codec.codecs.array.IntArrayCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;
import java.util.ArrayList;
import java.util.List;

/** Holds the active battery tier settings, their defaults, and upgrade costs. */
public final class BatteryUpgradeConfig {
    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 5;
    private static final int TIER_COUNT = MAX_TIER - MIN_TIER + 1;

    // These codecs read and write individual configuration fields and their arrays.
    private static final StringCodec STRING_CODEC = new StringCodec();
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final IntArrayCodec INT_ARRAY_CODEC = new IntArrayCodec();
    private static final ArrayCodec<String> STRING_ARRAY_CODEC =
            new ArrayCodec<>(STRING_CODEC, String[]::new);

    /** One item and quantity required to upgrade a battery to its next tier. */
    public static final class Requirement {
        private String itemId;
        private int quantity;

        // Normalize fields during decoding, just as the constructor does for code-created values.
        public static final BuilderCodec<Requirement> CODEC =
                BuilderCodec.builder(Requirement.class, Requirement::new)
                        .append(new KeyedCodec<>("ItemId", STRING_CODEC),
                                (requirement, value) -> requirement.itemId = normalizeItemId(value),
                                requirement -> requirement.itemId)
                        .add()
                        .append(new KeyedCodec<>("Quantity", INTEGER_CODEC),
                                (requirement, value) -> requirement.quantity = normalizeQuantity(value),
                                requirement -> requirement.quantity)
                        .add()
                        .build();

        /** Creates an empty requirement for the codec to populate. */
        public Requirement() {
            this("", 0);
        }

        /** Trims the item ID and prevents negative quantities. */
        public Requirement(String itemId, int quantity) {
            this.itemId = normalizeItemId(itemId);
            this.quantity = normalizeQuantity(quantity);
        }

        /** Returns the item identifier used by the upgrade cost. */
        public String getItemId() {
            return itemId;
        }

        /** Returns the number of items required. */
        public int getQuantity() {
            return quantity;
        }
    }

    // Array indices correspond to tiers 0 through 5 throughout this class.
    private static final String[] DEFAULT_TIER_NAMES = {
            "Basic",
            "Reinforced",
            "Industrial",
            "Advanced",
            "Precision",
            "Quantum"
    };
    private static final int[] DEFAULT_CAPACITY = {
            50_000,
            200_000,
            800_000,
            3_200_000,
            12_800_000,
            50_000_000
    };
    private static final int[] DEFAULT_MAX_TRANSFER = {
            5_000,
            20_000,
            80_000,
            320_000,
            1_280_000,
            5_000_000
    };
 
    // Keep active values separate from defaults so loading configuration cannot alter the defaults.
    private static String[] tierNames = DEFAULT_TIER_NAMES.clone();
    private static int[] capacity = DEFAULT_CAPACITY.clone();
    private static int[] maxTransfer = DEFAULT_MAX_TRANSFER.clone();

    /** Serializable configuration; missing fields retain their initialized defaults. */
    public static final class ConfigData {
        // Null decoded fields leave the default arrays intact.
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
                    .append(new KeyedCodec<>("Capacity", INT_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.capacity = value;
                                }
                            },
                            config -> config.capacity)
                    .add()
                    .append(new KeyedCodec<>("MaxTransfer", INT_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.maxTransfer = value;
                                }
                            },
                            config -> config.maxTransfer)
                    .add()
                    .build();

        // Give each decoded configuration its own copies of the default arrays and costs.
        private String[] tierNames = DEFAULT_TIER_NAMES.clone();
        private int[] capacity = DEFAULT_CAPACITY.clone();
        private int[] maxTransfer = DEFAULT_MAX_TRANSFER.clone();

        public ConfigData() {
        }
    }

    private BatteryUpgradeConfig() {
    }

    /** Creates a normalized requirement for the default cost table. */
    private static Requirement req(String itemId, int quantity) {
        return new Requirement(itemId, quantity);
    }

    /** Applies supplied values, filling missing tier entries from defaults and clamping numbers. */
    public static void applyConfig(ConfigData data) {
        if (data == null) {
            return;
        }
        tierNames = ConfigArrays.mergeStringArray(data.tierNames, DEFAULT_TIER_NAMES, TIER_COUNT);
        capacity = ConfigArrays.mergeIntArray(data.capacity, DEFAULT_CAPACITY, TIER_COUNT, 0);
        maxTransfer = ConfigArrays.mergeIntArray(data.maxTransfer, DEFAULT_MAX_TRANSFER, TIER_COUNT, 0);
    }

    /** Restricts an arbitrary tier to the valid range before indexing an array. */
    public static int clampTier(int tier) {
        if (tier < MIN_TIER) {
            return MIN_TIER;
        }
        if (tier > MAX_TIER) {
            return MAX_TIER;
        }
        return tier;
    }

    /** Reports whether the clamped tier can be upgraded further. */
    public static boolean hasNextTier(int tier) {
        return clampTier(tier) < MAX_TIER;
    }

    /** Returns the configured name for the clamped tier. */
    public static String getTierName(int tier) {
        return tierNames[clampTier(tier)];
    }

    /** Returns the configured energy capacity for the clamped tier. */
    public static int getCapacityForTier(int tier) {
        return capacity[clampTier(tier)];
    }

    /** Returns the configured maximum energy transfer for the clamped tier. */
    public static int getMaxTransferForTier(int tier) {
        return maxTransfer[clampTier(tier)];
    }

    /** Drops missing entries, blank IDs, and non-positive quantities from a cost row. */
    private static Requirement[] sanitizeRequirements(Requirement[] requirements) {
        if (requirements == null || requirements.length == 0) {
            return null;
        }
        // Create new requirement objects rather than sharing mutable decoded entries.
        List<Requirement> cleaned = new ArrayList<>(requirements.length);
        for (Requirement requirement : requirements) {
            if (requirement == null) {
                continue;
            }
            String itemId = normalizeItemId(requirement.itemId);
            int quantity = normalizeQuantity(requirement.quantity);
            if (itemId.isEmpty() || quantity <= 0) {
                continue;
            }
            cleaned.add(new Requirement(itemId, quantity));
        }
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.toArray(new Requirement[0]);
    }

    /** Converts null or whitespace-only IDs to an empty string and trims other IDs. */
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

    /** Quantities below zero are represented as zero. */
    private static int normalizeQuantity(int value) {
        return Math.max(0, value);
    }
}
