package HyProTechTeam.machine;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.simple.BooleanCodec;
import com.hypixel.hytale.codec.codecs.simple.IntegerCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

public class AreaMachineComponent extends MachineComponent {
    public static int BASE_AREA = 1;
    public static int MIN_AREA = 1;
    private static final int DEFAULT_BASE_AREA = 2;
    private static final int DEFAULT_MIN_AREA = 2;

    // Codecs
    private static final IntegerCodec INTEGER_CODEC = new IntegerCodec();
    private static final BooleanCodec BOOLEAN_CODEC = new BooleanCodec();

    public static final BuilderCodec<AreaMachineComponent> CODEC =
            BuilderCodec.<AreaMachineComponent>builder(
                            AreaMachineComponent.class,
                            AreaMachineComponent::new,
                            MachineComponent.CODEC)
                    .append(new KeyedCodec<>("WidthMin", INTEGER_CODEC),
                            (component, value) -> component.widthMin = clampArea(value),
                            component -> component.widthMin)
                    .add()
                    .append(new KeyedCodec<>("DepthMin", INTEGER_CODEC),
                            (component, value) -> component.depthMin = clampArea(value),
                            component -> component.depthMin)
                    .add()
                    .append(new KeyedCodec<>("HeightMin", INTEGER_CODEC),
                            (component, value) -> component.heightMin = clampArea(value),
                            component -> component.heightMin)
                    .add()
                    .append(new KeyedCodec<>("WidthMax", INTEGER_CODEC),
                            (component, value) -> component.widthMax = clampArea(value),
                            component -> component.widthMax)
                    .add()
                    .append(new KeyedCodec<>("DepthMax", INTEGER_CODEC),
                            (component, value) -> component.depthMax = clampArea(value),
                            component -> component.depthMax)
                    .add()
                    .append(new KeyedCodec<>("HeightMax", INTEGER_CODEC),
                            (component, value) -> component.heightMax = clampArea(value),
                            component -> component.heightMax)
                    .add()
                    .append(new KeyedCodec<>("Width", INTEGER_CODEC),
                            (component, value) -> component.width = value != null ? value : component.widthMin,
                            component -> component.width)
                    .add()
                    .append(new KeyedCodec<>("Depth", INTEGER_CODEC),
                            (component, value) -> component.depth = value != null ? value : component.depthMin,
                            component -> component.depth)
                    .add()
                    .append(new KeyedCodec<>("Height", INTEGER_CODEC),
                            (component, value) -> component.height = value != null ? value : component.heightMin,
                            component -> component.height)
                    .add()
                    .append(new KeyedCodec<>("AreaVisible", BOOLEAN_CODEC),
                            (component, value) -> component.areaVisible = value != null && value,
                            component -> component.areaVisible)
                    .add()
                    .append(new KeyedCodec<>("ReplaceMinedBlocks", BOOLEAN_CODEC),
                            (component, value) -> component.replaceMinedBlocks = value != null && value,
                            component -> component.replaceMinedBlocks)
                    .add().afterDecode(component -> {
                        // Checkout max
                        if (component.widthMax > 0 && component.widthMax < component.widthMin) {
                            component.widthMax = component.widthMin;
                        }
                        if (component.depthMax > 0 && component.depthMax < component.depthMin) {
                            component.depthMax = component.depthMin;
                        }
                        if (component.heightMax > 0 && component.heightMax < component.heightMin) {
                            component.heightMax = component.heightMin;
                        }
                        // Final checkout current
                        if (component.width > component.widthMax && component.width < component.widthMin) {
                            component.width = component.widthMin;
                        }
                        if (component.depth > component.depthMax && component.depth < component.depthMin) {
                            component.depth = component.depthMin;
                        }
                        if (component.height > component.heightMax && component.height < component.heightMin) {
                            component.height = component.heightMin;
                        }
                    })
                    .build();
    // Current size
    private int width = defaultAreaSize();
    private int depth = defaultAreaSize();
    private int height = defaultAreaSize();
    // Min size
    private int widthMin = defaultAreaSize();
    private int depthMin = defaultAreaSize();
    private int heightMin = defaultAreaSize();
    // Max size
    private int widthMax = defaultAreaSize();
    private int depthMax = defaultAreaSize();
    private int heightMax = defaultAreaSize();

    private boolean areaVisible;
    private boolean replaceMinedBlocks;

    public int getAreaWidth() {
        return width;
    }

    public void setAreaWidth(int val) {
        this.width = clampArea(val);
    }

    public int getAreaDepth() {
        return depth;
    }

    public void setAreaDepth(int val) {
        this.depth = clampArea(val);
    }
    
    public int getAreaHeight() {
        return height;
    }

    public void setAreaHeight(int val) {
        this.height = clampArea(val);
    }

    public int getWidthMin() {
        return widthMin;
    }

    public int getDepthMin() {
        return depthMin;
    }
    
    public int getHeightMin() {
        return heightMin;
    }

    public int getWidthMax() {
        return widthMax;
    }

    public int getDepthMax() {
        return depthMax;
    }
    
    public int getHeightMax() {
        return heightMax;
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
        copy.widthMin = widthMin;
        copy.depthMin = depthMin;
        copy.heightMin = heightMin;
        copy.widthMax = widthMax;
        copy.depthMax = depthMax;
        copy.heightMax = heightMax;
        copy.width = width;
        copy.depth = depth;
        copy.height = height;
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
        return Math.max(1, BASE_AREA);
    }

    private static int minAreaSize() {
        return Math.max(1, MIN_AREA);
    }

    public static int computeConsumptionForArea(int basePerSecond, int width, int depth) {
        int safeBase = Math.max(1, basePerSecond);
        int stepPerSecond = Math.max(1, (int) Math.round(safeBase * 0.1));
        int extraWidth = Math.max(0, width - BASE_AREA);
        int extraDepth = Math.max(0, depth - BASE_AREA);
        long totalPerSecond = (long)  safeBase + ((long) extraWidth + (long) extraDepth) * stepPerSecond;
        return totalPerSecond > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) totalPerSecond;
    }
}
