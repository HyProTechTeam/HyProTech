package HyProTechTeam.machine;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.simple.BooleanCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

public class AreaMachineComponent extends MachineComponent {
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final BooleanCodec BOOLEAN_CODEC = new BooleanCodec();

    public static final BuilderCodec<AreaMachineComponent> CODEC =
            BuilderCodec.<AreaMachineComponent>builder(
                            AreaMachineComponent.class,
                            AreaMachineComponent::new,
                            MachineComponent.CODEC)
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

    private int areaWidth = defaultAreaSize();
    private int areaDepth = defaultAreaSize();
    private boolean areaVisible;
    private boolean replaceMinedBlocks;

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

    @Override
    public Component<ChunkStore> clone() {
        AreaMachineComponent copy = new AreaMachineComponent();
        copyBaseTo(copy);
        copy.areaWidth = areaWidth;
        copy.areaDepth = areaDepth;
        copy.areaVisible = areaVisible;
        copy.replaceMinedBlocks = replaceMinedBlocks;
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
