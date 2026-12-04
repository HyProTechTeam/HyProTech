package HyProTechTeam.machine;

import HyProTechTeam.config.ConfigArrays;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.hypixel.hytale.codec.codecs.array.IntArrayCodec;
import com.hypixel.hytale.codec.codecs.simple.BooleanCodec;
import com.hypixel.hytale.codec.codecs.simple.DoubleCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;

public final class QuarryConfig {
    public static final int MIN_TIER = 0;
    public static final int MAX_TIER = 5;
    public static int BASE_AREA = 5;
    public static int MIN_AREA = 2;
    private static final int TICKS_PER_SECOND = 20;
    private static final int TIER_COUNT = MAX_TIER - MIN_TIER + 1;

    private static final StringCodec STRING_CODEC = new StringCodec();
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final DoubleCodec DOUBLE_CODEC = new DoubleCodec();
    private static final BooleanCodec BOOLEAN_CODEC = new BooleanCodec();
    private static final IntArrayCodec INT_ARRAY_CODEC = new IntArrayCodec();
    private static final ArrayCodec<String> STRING_ARRAY_CODEC =
            new ArrayCodec<>(STRING_CODEC, String[]::new);

    private static final int DEFAULT_BASE_AREA = 5;
    private static final int DEFAULT_MIN_AREA = 2;
    private static final double DEFAULT_BASIC_SPEED_SECONDS = 0.7;
    private static final double DEFAULT_QUANTUM_SPEED_SECONDS = 0.1;
    private static final int DEFAULT_BACKFILL_PLACE_DELAY_TICKS = 2;
    private static final int DEFAULT_BACKFILL_POST_DELAY_TICKS = 2;
    private static final boolean DEFAULT_FORCE_REPLACE_BLOCKS = false;

    private static final String[] DEFAULT_TIER_NAMES = {
            "Basic",
            "Reinforced",
            "Industrial",
            "Advanced",
            "Precision",
            "Quantum"
    };

    private static final int[] DEFAULT_MAX_AREA = {
            5,
            10,
            20,
            30,
            40,
            50
    };

    private static String[] tierNames = DEFAULT_TIER_NAMES.clone();
    private static int[] maxArea = DEFAULT_MAX_AREA.clone();
    private static double basicSpeedSeconds = DEFAULT_BASIC_SPEED_SECONDS;
    private static double quantumSpeedSeconds = DEFAULT_QUANTUM_SPEED_SECONDS;
    private static int backfillPlaceDelayTicks = DEFAULT_BACKFILL_PLACE_DELAY_TICKS;
    private static int backfillPostDelayTicks = DEFAULT_BACKFILL_POST_DELAY_TICKS;
    private static boolean forceReplaceBlocks = DEFAULT_FORCE_REPLACE_BLOCKS;

    public static final class ConfigData {
        public static final BuilderCodec<ConfigData> CODEC =
                BuilderCodec.builder(ConfigData.class, ConfigData::new)
                    .append(new KeyedCodec<>("BaseArea", INTEGER_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.baseArea = value;
                                }
                            },
                            config -> config.baseArea)
                    .add()
                    .append(new KeyedCodec<>("MinArea", INTEGER_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.minArea = value;
                                }
                            },
                            config -> config.minArea)
                    .add()
                    .append(new KeyedCodec<>("BasicSpeedSeconds", DOUBLE_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.basicSpeedSeconds = value;
                                }
                            },
                            config -> config.basicSpeedSeconds)
                    .add()
                    .append(new KeyedCodec<>("QuantumSpeedSeconds", DOUBLE_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.quantumSpeedSeconds = value;
                                }
                            },
                            config -> config.quantumSpeedSeconds)
                    .add()
                    .append(new KeyedCodec<>("BackfillPlaceDelayTicks", INTEGER_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.backfillPlaceDelayTicks = value;
                                }
                            },
                            config -> config.backfillPlaceDelayTicks)
                    .add()
                    .append(new KeyedCodec<>("BackfillPostDelayTicks", INTEGER_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.backfillPostDelayTicks = value;
                                }
                            },
                            config -> config.backfillPostDelayTicks)
                    .add()
                    .append(new KeyedCodec<>("TierNames", STRING_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.tierNames = value;
                                }
                            },
                            config -> config.tierNames)
                    .add()
                    .append(new KeyedCodec<>("MaxArea", INT_ARRAY_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.maxArea = value;
                                }
                            },
                            config -> config.maxArea)
                    .add()
                    .append(new KeyedCodec<>("ForceReplaceBlocks", BOOLEAN_CODEC),
                            (config, value) -> {
                                if (value != null) {
                                    config.forceReplaceBlocks = value;
                                }
                            },
                            config -> config.forceReplaceBlocks)
                    .add()
                    .build();

        private int baseArea = DEFAULT_BASE_AREA;
        private int minArea = DEFAULT_MIN_AREA;
        private double basicSpeedSeconds = DEFAULT_BASIC_SPEED_SECONDS;
        private double quantumSpeedSeconds = DEFAULT_QUANTUM_SPEED_SECONDS;
        private int backfillPlaceDelayTicks = DEFAULT_BACKFILL_PLACE_DELAY_TICKS;
        private int backfillPostDelayTicks = DEFAULT_BACKFILL_POST_DELAY_TICKS;
        private String[] tierNames = DEFAULT_TIER_NAMES.clone();
        private int[] maxArea = DEFAULT_MAX_AREA.clone();
        private boolean forceReplaceBlocks = DEFAULT_FORCE_REPLACE_BLOCKS;

        public ConfigData() {
        }
    }

    private QuarryConfig() {
    }

    public static void applyConfig(ConfigData data) {
        if (data == null) {
            return;
        }
        int baseAreaValue = Math.max(1, data.baseArea);
        int minAreaValue = Math.max(1, data.minArea);
        if (baseAreaValue < minAreaValue) {
            baseAreaValue = minAreaValue;
        }
        BASE_AREA = baseAreaValue;
        MIN_AREA = minAreaValue;

        basicSpeedSeconds = normalizeSpeedSeconds(data.basicSpeedSeconds, DEFAULT_BASIC_SPEED_SECONDS);
        quantumSpeedSeconds = normalizeSpeedSeconds(data.quantumSpeedSeconds, DEFAULT_QUANTUM_SPEED_SECONDS);
        backfillPlaceDelayTicks =
                normalizeDelayTicks(data.backfillPlaceDelayTicks, DEFAULT_BACKFILL_PLACE_DELAY_TICKS);
        backfillPostDelayTicks =
                normalizeDelayTicks(data.backfillPostDelayTicks, DEFAULT_BACKFILL_POST_DELAY_TICKS);

        tierNames = ConfigArrays.mergeStringArray(data.tierNames, DEFAULT_TIER_NAMES, TIER_COUNT);
        maxArea = ConfigArrays.mergeIntArray(data.maxArea, DEFAULT_MAX_AREA, TIER_COUNT, MIN_AREA);
        clampMaxArea();
        forceReplaceBlocks = data.forceReplaceBlocks;
    }

    public static int clampTier(int tier) {
        if (tier < MIN_TIER) {
            return MIN_TIER;
        }
        if (tier > MAX_TIER) {
            return MAX_TIER;
        }
        return tier;
    }

    public static boolean hasNextTier(int tier) {
        return clampTier(tier) < MAX_TIER;
    }

    public static String getTierName(int tier) {
        return tierNames[clampTier(tier)];
    }

    public static int getMaxAreaForTier(int tier) {
        return maxArea[clampTier(tier)];
    }

    public static int clampAreaForTier(int tier, int value) {
        int max = getMaxAreaForTier(tier);
        if (value < MIN_AREA) {
            return MIN_AREA;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

/*     public static int computeConsumptionForArea(int tier, int width, int depth) {
        int basePerSecond =  getConsumptionPerSecond(tier) ;
        int stepPerSecond = Math.max(1, (int) Math.round(basePerSecond * 0.1));
        int extraWidth = Math.max(0, width - BASE_AREA);
        int extraDepth = Math.max(0, depth - BASE_AREA);
        int extraSteps = extraWidth + extraDepth;
        long totalPerSecond = (long) basePerSecond + (long) extraSteps * stepPerSecond;
        return totalPerSecond > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) totalPerSecond;
    } */

    public static int computeConsumptionForArea(int basePerSecond, int width, int depth) {
        int safeBase = Math.max(1, basePerSecond);
        int stepPerSecond = Math.max(1, (int) Math.round(safeBase * 0.1));
        int extraWidth = Math.max(0, width - BASE_AREA);
        int extraDepth = Math.max(0, depth - BASE_AREA);
        long totalPerSecond = (long)  safeBase + ((long) extraWidth + (long) extraDepth) * stepPerSecond;
        return totalPerSecond > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) totalPerSecond;
    }

    public static int getMiningDelayTicks(int tier) {
        double seconds = getMiningSecondsForTier(tier);
        return Math.max(1, (int) Math.round(seconds * TICKS_PER_SECOND));
    }

    public static double getMiningSecondsForTier(int tier) {
        int safeTier = clampTier(tier);
        if (MAX_TIER == MIN_TIER) {
            return basicSpeedSeconds;
        }
        double ratio = (double) (safeTier - MIN_TIER) / (double) (MAX_TIER - MIN_TIER);
        return basicSpeedSeconds + (quantumSpeedSeconds - basicSpeedSeconds) * ratio;
    }

    public static int getBackfillPlaceDelayTicks() {
        return backfillPlaceDelayTicks;
    }

    public static int getBackfillPostDelayTicks() {
        return backfillPostDelayTicks;
    }

    public static boolean isForceReplaceBlocks() {
        return forceReplaceBlocks;
    }

    private static void clampMaxArea() {
        for (int i = 0; i < maxArea.length; i++) {
            if (maxArea[i] < MIN_AREA) {
                maxArea[i] = MIN_AREA;
            }
        }
    }

    private static double normalizeSpeedSeconds(Double value, double fallback) {
        if (value == null) {
            return fallback;
        }
        return normalizeSpeedSeconds(value.doubleValue(), fallback);
    }

    private static double normalizeSpeedSeconds(double value, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(0.01, value);
    }

    private static int normalizeDelayTicks(Integer value, int fallback) {
        if (value == null) {
            return fallback;
        }
        return normalizeDelayTicks(value.intValue(), fallback);
    }

    private static int normalizeDelayTicks(int value, int fallback) {
        if (value < 0) {
            return fallback;
        }
        return value;
    }
}
