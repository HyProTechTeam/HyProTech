package HyProTechTeam.machine;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.validation.Validators;
import com.hypixel.hytale.codec.codecs.simple.BooleanCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

/** Persistent machine identity, progress, and quarry-area settings for a block entity. */
public class MachineComponent implements Component<ChunkStore> {
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final StringCodec STRING_CODEC = new StringCodec();
    private static final BooleanCodec BOOLEAN_CODEC = new BooleanCodec();

    // Supply defaults for missing fields and normalize decoded quarry dimensions.
    public static final BuilderCodec<MachineComponent> CODEC =
            BuilderCodec.<MachineComponent>builder(MachineComponent.class, MachineComponent::new)
                    .append(new KeyedCodec<>("MachineId", STRING_CODEC),
                            (component, value) -> component.machineId = value == null ? "" : value,
                            component -> component.machineId)
                    .add()
                    .append(new KeyedCodec<>("Tier", INTEGER_CODEC),
                            (component, value) -> component.tier = value,
                            component -> component.tier)
                    .addValidator(Validators.nonNull())
                    .addValidator(Validators.range(0, 10))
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
                    .build();

    private String machineId = "";
    private int tier;
    private int progress;
    private int progressMax;
    private boolean enabled = true;
    private boolean working;
    private int lastAnimTier;
    private transient long nextSoundMs;

    /** Returns the machine type identifier. */
    public String getMachineId() {
        return machineId;
    }

    /** Stores an empty ID instead of null. */
    public void setMachineId(String machineId) {
        this.machineId = machineId == null ? "" : machineId;
    }

    /** Returns the machine upgrade tier. */
    public int getTier() {
        return tier;
    }

    /** Prevents a negative machine tier. */
    public void setTier(int tier) {
        this.tier = Math.max(0, tier);
    }

    /** Returns current processing progress. */
    public int getProgress() {
        return progress;
    }

    /** Prevents negative machine progress. */
    public void setProgress(int progress) {
        this.progress = Math.max(0, progress);
    }

    /** Returns the processing progress threshold. */
    public int getProgressMax() {
        return progressMax;
    }

    /** Prevents a negative progress threshold. */
    public void setProgressMax(int progressMax) {
        this.progressMax = Math.max(0, progressMax);
    }

    /** Returns whether the machine is enabled. */
    public boolean isEnabled() {
        return enabled;
    }

    /** Sets whether the machine is enabled. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Returns whether the machine is currently working. */
    public boolean isWorking() {
        return working;
    }

    /** Sets the machine's current working flag. */
    public void setWorking(boolean working) {
        this.working = working;
    }

    /** Returns the last animation tier recorded on the component. */
    public int getLastAnimTier() {
        return lastAnimTier;
    }

    /** Stores a non-negative last animation tier. */
    public void setLastAnimTier(int lastAnimTier) {
        this.lastAnimTier = Math.max(0, lastAnimTier);
    }

    /** Returns the runtime deadline for the next machine sound. */
    public long getNextSoundMs() {
        return nextSoundMs;
    }

    /** Sets the runtime deadline for the next machine sound. */
    public void setNextSoundMs(long nextSoundMs) {
        this.nextSoundMs = nextSoundMs;
    }

    protected void copyBaseTo(MachineComponent target) {
        target.machineId = machineId;
        target.tier = tier;
        target.progress = progress;
        target.progressMax = progressMax;
        target.enabled = enabled;
        target.working = working;
        target.lastAnimTier = lastAnimTier;
        target.nextSoundMs = nextSoundMs;
    }

    /** Copies machine fields and the runtime sound timestamp into a new component. */
    @Override
    public Component<ChunkStore> clone() {
        MachineComponent copy = new MachineComponent();
        copyBaseTo(copy);
        return copy;
    }

    /** Uses the same explicit field copy for serialization. */
    @Override
    public Component<ChunkStore> cloneSerializable() {
        return clone();
    }
}
