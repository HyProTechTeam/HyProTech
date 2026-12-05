package HyProTechTeam.machine;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.validation.Validators;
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

    public long getNextSoundMs() {
        return nextSoundMs;
    }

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

    @Override
    public Component<ChunkStore> clone() {
        MachineComponent copy = new MachineComponent();
        copyBaseTo(copy);
        return copy;
    }

    @Override
    public Component<ChunkStore> cloneSerializable() {
        return clone();
    }
}
