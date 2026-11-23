package HyProTechTeam.machine;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.simple.BooleanCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

public class MachineComponent implements Component<ChunkStore> {
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final StringCodec STRING_CODEC = new StringCodec();
    private static final BooleanCodec BOOLEAN_CODEC = new BooleanCodec();

    public static final BuilderCodec<MachineComponent> CODEC =
            BuilderCodec.<MachineComponent>builder(MachineComponent.class, MachineComponent::new)
                    .append(new KeyedCodec<>("MachineId", STRING_CODEC),
                            (component, value) -> component.machineId = value == null ? "" : value,
                            component -> component.machineId)
                    .add()
                    .append(new KeyedCodec<>("Tier", INTEGER_CODEC),
                            (component, value) -> component.tier = value == null ? 0 : value,
                            component -> component.tier)
                    .add()
                    .append(new KeyedCodec<>("Progress", INTEGER_CODEC),
                            (component, value) -> component.progress = value == null ? 0 : value,
                            component -> component.progress)
                    .add()
                    .append(new KeyedCodec<>("ProgressMax", INTEGER_CODEC),
                            (component, value) -> component.progressMax = value == null ? 0 : value,
                            component -> component.progressMax)
                    .add()
                    .append(new KeyedCodec<>("Enabled", BOOLEAN_CODEC),
                            (component, value) -> component.enabled = value == null || value,
                            component -> component.enabled)
                    .add()
                    .append(new KeyedCodec<>("Working", BOOLEAN_CODEC),
                            (component, value) -> component.working = value != null && value,
                            component -> component.working)
                    .add()
                    .append(new KeyedCodec<>("LastAnimTier", INTEGER_CODEC),
                            (component, value) -> component.lastAnimTier = value == null ? 0 : value,
                            component -> component.lastAnimTier)
                    .add()
                    .append(new KeyedCodec<>("AreaWidth", INTEGER_CODEC),
                            (component, value) -> component.areaWidth = clampArea(value),
                            component -> component.areaWidth)
                    .add()
                    .append(new KeyedCodec<>("AreaDepth", INTEGER_CODEC),
                            (component, value) -> component.areaDepth = clampArea(value),
                            component -> component.areaDepth)
                    .add()
                    .append(new KeyedCodec<>("AreaVisible", BOOLEAN_CODEC),
                            (component, value) -> component.areaVisible = value != null && value,
                            component -> component.areaVisible)
                    .add()
                    .append(new KeyedCodec<>("ReplaceMinedBlocks", BOOLEAN_CODEC),
                            (component, value) -> component.replaceMinedBlocks = value != null && value,
                            component -> component.replaceMinedBlocks)
                    .add()
                    .build();

    private String machineId = "";
    private int tier;
    private int progress;
    private int progressMax;
    private boolean enabled = true;
    private boolean working;
    private int lastAnimTier;
    private int areaWidth = defaultAreaSize();
    private int areaDepth = defaultAreaSize();
    private boolean areaVisible;
    private boolean replaceMinedBlocks;
    private transient long nextSoundMs;

    public String getMachineId() {
        return machineId;
    }

    public void setMachineId(String machineId) {
        this.machineId = machineId == null ? "" : machineId;
    }

    public int getTier() {
        return tier;
    }

    public void setTier(int tier) {
        this.tier = Math.max(0, tier);
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = Math.max(0, progress);
    }

    public int getProgressMax() {
        return progressMax;
    }

    public void setProgressMax(int progressMax) {
        this.progressMax = Math.max(0, progressMax);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isWorking() {
        return working;
    }

    public void setWorking(boolean working) {
        this.working = working;
    }

    public int getLastAnimTier() {
        return lastAnimTier;
    }

    public void setLastAnimTier(int lastAnimTier) {
        this.lastAnimTier = Math.max(0, lastAnimTier);
    }

    public int getAreaWidth() {
        return areaWidth;
    }

    public void setAreaWidth(int areaWidth) {
        this.areaWidth = clampArea(areaWidth);
    }

    public int getAreaDepth() {
        return areaDepth;
    }

    public void setAreaDepth(int areaDepth) {
        this.areaDepth = clampArea(areaDepth);
    }

    public boolean isAreaVisible() {
        return areaVisible;
    }

    public void setAreaVisible(boolean areaVisible) {
        this.areaVisible = areaVisible;
    }

    public boolean isReplaceMinedBlocks() {
        return replaceMinedBlocks;
    }

    public void setReplaceMinedBlocks(boolean replaceMinedBlocks) {
        this.replaceMinedBlocks = replaceMinedBlocks;
    }

    public long getNextSoundMs() {
        return nextSoundMs;
    }

    public void setNextSoundMs(long nextSoundMs) {
        this.nextSoundMs = nextSoundMs;
    }

    @Override
    public Component<ChunkStore> clone() {
        MachineComponent copy = new MachineComponent();
        copy.machineId = machineId;
        copy.tier = tier;
        copy.progress = progress;
        copy.progressMax = progressMax;
        copy.enabled = enabled;
        copy.working = working;
        copy.lastAnimTier = lastAnimTier;
        copy.areaWidth = areaWidth;
        copy.areaDepth = areaDepth;
        copy.areaVisible = areaVisible;
        copy.replaceMinedBlocks = replaceMinedBlocks;
        copy.nextSoundMs = nextSoundMs;
        return copy;
    }

    @Override
    public Component<ChunkStore> cloneSerializable() {
        return clone();
    }

    private static int clampArea(Integer value) {
        int defaultSize = defaultAreaSize();
        int minSize = minAreaSize();
        if (value == null || value <= 0) {
            return defaultSize;
        }
        if (value < minSize) {
            return minSize;
        }
        return value;
    }

    private static int defaultAreaSize() {
        return Math.max(1, QuarryConfig.BASE_AREA);
    }

    private static int minAreaSize() {
        return Math.max(1, QuarryConfig.MIN_AREA);
    }

}