package HyProTechTeam.ui;

import HyProTechTeam.machine.MachineItemAccess;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackSlotTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.ListTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.SlotTransaction;
import com.hypixel.hytale.server.core.ui.ItemGridSlot;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.BlockAccessor;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Intermediate base page for machines with #InputGrid and #OutputGrid.
 * Inherits world, ECS component, and upgrade management from {@link GenericMachineUi}.
 */
public abstract class BaseDnDPage extends GenericMachineUi<MachineUiEvent> implements WindowlessPage {
    protected static final String ACTION_DRAG_START = "DragStart";
    protected static final String ACTION_INPUT_CLICK = "InputClick";
    protected static final String ACTION_OUTPUT_CLICK = "OutputClick";
    protected static final String ACTION_INVENTORY_CLICK = "InventoryClick";
    protected static final String ACTION_INPUT_DROP = "InputDrop";
    protected static final String ACTION_OUTPUT_DROP = "OutputDrop";
    protected static final String ACTION_INVENTORY_DROP = "InventoryDrop";

    protected static final long CLICK_CURSOR_TIMEOUT_MS = 5000L;
    protected static final long DRAG_DEDUP_WINDOW_MS = 120L;
    protected static final long DRAG_SOURCE_WINDOW_MS = 1500L;
    protected static final long INPUT_DROP_SUPPRESS_MS = 250L;

    // ItemGrid index mapping follows UI order in machine layouts.
    protected static final int GRID_INDEX_RECIPE = 0;
    protected static final int GRID_INDEX_INPUT = 1;
    protected static final int GRID_INDEX_OUTPUT = 2;
    protected static final int GRID_INDEX_PLAYER = 3;

    protected String lastInputKey = "";
    protected String lastOutputKey = "";
    protected String lastDragKey = "";
    protected long lastDragMs;
    protected DragSnapshot lastDragSource;
    protected DragSnapshot clickCursor;
    protected boolean suppressNextDrag;
    protected long lastInputDropMs;
    protected String lastInputDropItemId;
    protected long lastInputToInventoryMs;
    protected String lastInputToInventoryItemId;

    protected BaseDnDPage(PlayerRef playerRef, Ref<ChunkStore> blockRef) {
        super(playerRef, blockRef, MachineUiEvent.CODEC);
    }

    protected abstract int getInputSlotCount();

    protected abstract int getOutputSlotCount();

    protected short getInputSlotStart() {
        return 0;
    }

    protected short getOutputSlotStart() {
        return (short) getInputSlotCount();
    }

    protected short getOutputSlotEnd() {
        return (short) (getOutputSlotStart() + getOutputSlotCount() - 1);
    }

    protected void onMachineContainerChanged(Store<EntityStore> store) {
        // Optional hook for subclasses to refresh recipe/bonus views after inventory moves.
    }

    protected void bindGridEvents(UIEventBuilder uiEventBuilder) {
        if (uiEventBuilder == null) {
            return;
        }
        bindDrag(uiEventBuilder, "#InputGrid", ACTION_INPUT_DROP);
        bindDrag(uiEventBuilder, "#OutputGrid", ACTION_OUTPUT_DROP);
        bindClick(uiEventBuilder, "#InputGrid", ACTION_INPUT_CLICK);
        bindClick(uiEventBuilder, "#OutputGrid", ACTION_OUTPUT_CLICK);
    }

    private void bindDrag(UIEventBuilder uiEventBuilder, String selector, String action) {
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotClickPressWhileDragging,
                selector,
                EventData.of("Action", ACTION_DRAG_START));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.Dropped,
                selector,
                EventData.of("Action", action));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotClickReleaseWhileDragging,
                selector,
                EventData.of("Action", action));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotMouseDragCompleted,
                selector,
                EventData.of("Action", action));
    }

    private void bindClick(UIEventBuilder uiEventBuilder, String selector, String action) {
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotClicking,
                selector,
                EventData.of("Action", action));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotDoubleClicking,
                selector,
                EventData.of("Action", action));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotClickReleaseWhileDragging,
                selector,
                EventData.of("Action", action));
        uiEventBuilder.addEventBinding(
                CustomUIEventBindingType.SlotMouseDragCompleted,
                selector,
                EventData.of("Action", action));
    }

    protected boolean handleGridAction(Store<EntityStore> store, MachineUiEvent data) {
        if (data == null || data.getAction() == null) {
            return false;
        }
        String action = data.getAction();
        if (ACTION_DRAG_START.equalsIgnoreCase(action)) {
            captureDragSource(data);
            return true;
        }
        if (ACTION_INPUT_CLICK.equalsIgnoreCase(action)) {
            if (!handleClickDrop(store, data, GridType.INPUT)) {
                captureClickSource(GridType.INPUT, data);
                sendUpdate(new UICommandBuilder());
            }
            return true;
        }
        if (ACTION_OUTPUT_CLICK.equalsIgnoreCase(action)) {
            if (!handleClickDrop(store, data, GridType.OUTPUT)) {
                captureClickSource(GridType.OUTPUT, data);
                sendUpdate(new UICommandBuilder());
            }
            return true;
        }
        if (ACTION_INVENTORY_CLICK.equalsIgnoreCase(action)) {
            if (!handleClickDrop(store, data, GridType.PLAYER)) {
                captureClickSource(GridType.PLAYER, data);
                sendUpdate(new UICommandBuilder());
            }
            return true;
        }
        if (isDragAction(action)) {
            handleDrag(store, data);
            return true;
        }
        return false;
    }

    /** Recognizes drop actions targeting a machine or player inventory grid. */
    protected boolean isDragAction(String action) {
        if (action == null) {
            return false;
        }
        return ACTION_INPUT_DROP.equalsIgnoreCase(action)
                || ACTION_OUTPUT_DROP.equalsIgnoreCase(action)
                || ACTION_INVENTORY_DROP.equalsIgnoreCase(action);
    }

    /** Refreshes machine input and output grids from the loaded block container. */
    protected boolean updateSlots(UICommandBuilder update) {
        if (update == null || playerRef == null) {
            return false;
        }
        Ref<EntityStore> playerEntityRef = playerRef.getReference();
        if (playerEntityRef == null || !playerEntityRef.isValid()) {
            return false;
        }
        Store<EntityStore> store = playerEntityRef.getStore();
        ItemContainer container = resolveMachineContainer(store);
        return updateMachineSlots(update, container);
    }

    /** Updates input and output grids when their stacks change. */
    protected boolean updateMachineSlots(UICommandBuilder update, ItemContainer container) {
        if (update == null) {
            return false;
        }
        if (container == null) {
            return updateEmptyMachineSlots(update);
        }

        String inputKey = buildInputKey(container);
        String outputKey = buildOutputKey(container);
        boolean changed = false;

        if (!inputKey.equals(lastInputKey)) {
            update.set("#InputGrid.Slots", buildInputSlots(container));
            lastInputKey = inputKey;
            changed = true;
        }
        if (!outputKey.equals(lastOutputKey)) {
            update.set("#OutputGrid.Slots", buildOutputSlots(container));
            lastOutputKey = outputKey;
            changed = true;
        }

        return changed;
    }

    /** Clears machine grids when their container is unavailable. */
    protected boolean updateEmptyMachineSlots(UICommandBuilder update) {
        if (update == null) {
            return false;
        }
        boolean changed = false;
        if (!"empty".equals(lastInputKey)) {
            update.set("#InputGrid.Slots", buildEmptySlots(getInputSlotCount(), true));
            lastInputKey = "empty";
            changed = true;
        }
        if (!"empty".equals(lastOutputKey)) {
            update.set("#OutputGrid.Slots", buildEmptySlots(getOutputSlotCount(), true));
            lastOutputKey = "empty";
            changed = true;
        }
        return changed;
    }

    /** Refreshes and sends machine slot changes after an inventory operation. */
    protected boolean refreshSlots(Store<EntityStore> store) {
        UICommandBuilder update = new UICommandBuilder();
        if (updateSlots(update)) {
            sendUpdate(update);
            onMachineContainerChanged(store);
            return true;
        }
        return false;
    }

    /** Resolves the machine's item container only if the target chunk is loaded. */
    protected ItemContainer resolveMachineContainer(Store<EntityStore> store) {
        World world = getWorld(store);
        if (world == null) {
            return null;
        }
        Vector3i pos = resolveBlockPosition(world);
        if (pos == null) {
            return null;
        }
        long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
        if (BlockAccessor.loaded(world, chunkIndex) == null) {
            return null;
        }
        return MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
    }

    /** Creates the requested number of empty interactive grid slots. */
    protected List<ItemGridSlot> buildEmptySlots(int count, boolean skipQualityBackground) {
        List<ItemGridSlot> slots = new ArrayList<>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            slots.add(createSlot(null, skipQualityBackground));
        }
        return slots;
    }

    /** Builds the fixed set of machine input-grid slots. */
    protected List<ItemGridSlot> buildInputSlots(ItemContainer container) {
        int inputCount = getInputSlotCount();
        List<ItemGridSlot> slots = new ArrayList<>(inputCount);
        for (int i = 0; i < inputCount; i++) {
            slots.add(createSlot(getInputStack(container, i), true));
        }
        return slots;
    }

    /** Builds the fixed set of machine output-grid slots. */
    protected List<ItemGridSlot> buildOutputSlots(ItemContainer container) {
        int outputCount = getOutputSlotCount();
        List<ItemGridSlot> slots = new ArrayList<>(outputCount);
        for (int i = 0; i < outputCount; i++) {
            slots.add(createSlot(getOutputStack(container, i), true));
        }
        return slots;
    }

    /** Maps an input-grid index to its machine-container slot. */
    protected ItemStack getInputStack(ItemContainer container, int inputIndex) {
        if (container == null || inputIndex < 0 || inputIndex >= getInputSlotCount()) {
            return null;
        }
        short slot = (short) (getInputSlotStart() + inputIndex);
        if (slot < 0 || slot >= container.getCapacity()) {
            return null;
        }
        return container.getItemStack(slot);
    }

    /** Maps an output-grid index to its machine-container slot. */
    protected ItemStack getOutputStack(ItemContainer container, int outputIndex) {
        if (container == null || outputIndex < 0 || outputIndex >= getOutputSlotCount()) {
            return null;
        }
        short slot = (short) (getOutputSlotStart() + outputIndex);
        if (slot < 0 || slot >= container.getCapacity()) {
            return null;
        }
        return container.getItemStack(slot);
    }

    /** Finds the first nonempty input stack for bonus-drop previews. */
    protected ItemStack getFirstInputStack(ItemContainer container) {
        if (container == null) {
            return null;
        }
        int inputCount = getInputSlotCount();
        for (int i = 0; i < inputCount; i++) {
            ItemStack stack = getInputStack(container, i);
            if (stack != null && !ItemStack.isEmpty(stack)) {
                return stack;
            }
        }
        return null;
    }

    /** Creates an interactive grid slot and copies its stack for display. */
    protected ItemGridSlot createSlot(ItemStack stack, boolean skipQualityBackground) {
        ItemGridSlot slot = new ItemGridSlot();
        boolean hasItem = stack != null && !ItemStack.isEmpty(stack);
        // Allow drops into empty slots; otherwise input grid cannot accept items by drag.
        slot.setActivatable(true);
        slot.setSkipItemQualityBackground(skipQualityBackground);
        if (hasItem) {
            slot.setItemStack(new ItemStack(stack.getItemId(), stack.getQuantity(), stack.getMetadata()));
        }
        return slot;
    }

    /** Builds a change-detection key from all input slots. */
    private String buildInputKey(ItemContainer container) {
        StringBuilder key = new StringBuilder();
        int inputCount = getInputSlotCount();
        for (int i = 0; i < inputCount; i++) {
            appendStackKey(key, getInputStack(container, i));
        }
        return key.toString();
    }

    /** Builds a change-detection key from all output slots. */
    private String buildOutputKey(ItemContainer container) {
        StringBuilder key = new StringBuilder();
        int outputCount = getOutputSlotCount();
        for (int i = 0; i < outputCount; i++) {
            appendStackKey(key, getOutputStack(container, i));
        }
        return key.toString();
    }

    private void appendStackKey(StringBuilder key, ItemStack stack) {
        if (stack == null || ItemStack.isEmpty(stack)) {
            key.append("|");
            return;
        }
        key.append(stack.getItemId())
                .append(':')
                .append(stack.getQuantity());
        if (stack.getMetadata() != null) {
            key.append(':').append(stack.getMetadata().hashCode());
        }
        key.append('|');
    }

    private boolean handleClickDrop(Store<EntityStore> store, MachineUiEvent data, GridType targetGrid) {
        if (store == null || data == null || targetGrid == null) {
            return false;
        }
        Integer targetSlot = data.getSlotIndex();
        if (targetSlot == null) {
            return false;
        }
        String action = actionForTarget(targetGrid);
        if (action == null) {
            return false;
        }
        boolean hasExplicitSource =
                data.getSourceSlotId() != null
                        || data.getSourceInventorySectionId() != null
                        || data.getSourceItemGridIndex() != null;
        if (hasExplicitSource) {
            MachineUiEvent dropEvent = copyAsDropEvent(action, targetSlot, data);
            handleDrag(store, dropEvent);
            suppressNextDrag = true;
            lastDragSource = null;
            return true;
        }

        DragSnapshot cursor = getActiveClickCursor();
        if (cursor != null) {
            if (cursor.grid == targetGrid && cursor.slotId == targetSlot) {
                clickCursor = null;
                sendUpdate(new UICommandBuilder());
                return true;
            }
            MachineUiEvent dropEvent = buildSnapshotDropEvent(action, targetSlot, data.getTarget(), cursor);
            handleDrag(store, dropEvent);
            suppressNextDrag = true;
            clickCursor = null;
            lastDragSource = null;
            return true;
        }

        DragSnapshot snapshot = getRecentDragSource();
        if (snapshot == null) {
            Inventory inventory = getPlayerInventoryFull(store);
            ItemContainer machineContainer = resolveMachineContainer(store);
            SlotRef sourceRef = resolveSlotRef(
                    targetGrid,
                    targetSlot,
                    inventory,
                    machineContainer,
                    PlayerIndexMode.COMBINED);
            ItemStack stack = slotRefStack(sourceRef);
            if (stack == null || ItemStack.isEmpty(stack)) {
                return false;
            }
            clickCursor = new DragSnapshot(
                    targetGrid,
                    targetSlot,
                    stack.getItemId(),
                    stack.getQuantity(),
                    System.currentTimeMillis());
            sendUpdate(new UICommandBuilder());
            return true;
        }
        if (snapshot.grid == targetGrid && snapshot.slotId == targetSlot) {
            return false;
        }

        MachineUiEvent dropEvent = buildSnapshotDropEvent(action, targetSlot, data.getTarget(), snapshot);
        handleDrag(store, dropEvent);
        lastDragSource = null;
        return true;
    }

    private MachineUiEvent copyAsDropEvent(String action, Integer targetSlot, MachineUiEvent data) {
        MachineUiEvent dropEvent = new MachineUiEvent();
        dropEvent.setAction(action);
        dropEvent.setSlotIndex(targetSlot);
        dropEvent.setTarget(data.getTarget());
        dropEvent.setSourceInventorySectionId(data.getSourceInventorySectionId());
        dropEvent.setSourceItemGridIndex(data.getSourceItemGridIndex());
        dropEvent.setSourceSlotId(data.getSourceSlotId());
        dropEvent.setItemStackId(data.getItemStackId());
        dropEvent.setItemStackQuantity(data.getItemStackQuantity());
        dropEvent.setDragItemStackId(data.getDragItemStackId());
        dropEvent.setDragItemStackQuantity(data.getDragItemStackQuantity());
        dropEvent.setDragSourceInventorySectionId(data.getDragSourceInventorySectionId());
        dropEvent.setDragSourceItemGridIndex(data.getDragSourceItemGridIndex());
        dropEvent.setDragSourceSlotId(data.getDragSourceSlotId());
        return dropEvent;
    }

    private MachineUiEvent buildSnapshotDropEvent(
            String action,
            Integer targetSlot,
            String target,
            DragSnapshot snapshot) {
        MachineUiEvent dropEvent = new MachineUiEvent();
        String sourceSectionId = gridSectionId(snapshot.grid);
        Integer sourceGridIndex = gridIndexFor(snapshot.grid);
        Integer quantity = snapshot.quantity > 0 ? snapshot.quantity : null;

        dropEvent.setAction(action);
        dropEvent.setSlotIndex(targetSlot);
        dropEvent.setTarget(target);
        dropEvent.setSourceInventorySectionId(sourceSectionId);
        dropEvent.setSourceItemGridIndex(sourceGridIndex);
        dropEvent.setSourceSlotId(snapshot.slotId);
        dropEvent.setItemStackId(snapshot.itemId);
        dropEvent.setItemStackQuantity(quantity);
        dropEvent.setDragItemStackId(snapshot.itemId);
        dropEvent.setDragItemStackQuantity(quantity);
        dropEvent.setDragSourceInventorySectionId(sourceSectionId);
        dropEvent.setDragSourceItemGridIndex(sourceGridIndex);
        dropEvent.setDragSourceSlotId(snapshot.slotId);
        return dropEvent;
    }

    private void handleDrag(Store<EntityStore> store, MachineUiEvent data) {
        boolean updateSent = false;
        try {
            if (store == null || data == null) {
                return;
            }
            if (suppressNextDrag) {
                suppressNextDrag = false;
                return;
            }
            clickCursor = null;

            GridType targetGrid = resolveTargetGrid(data.getAction());
            if (targetGrid == null) {
                return;
            }
            World world = getWorld(store);
            if (world == null) {
                return;
            }
            Vector3i pos = resolveBlockPosition(world);
            if (pos == null) {
                return;
            }
            long chunkIndex = ChunkUtil.indexChunkFromBlock(pos.getX(), pos.getZ());
            if (BlockAccessor.loaded(world, chunkIndex) == null) {
                return;
            }

            ItemContainer machineContainer =
                    MachineItemAccess.getContainer(world, pos.getX(), pos.getY(), pos.getZ());
            Inventory inventory = getPlayerInventoryFull(store);

            String sourceSectionId = firstNonEmpty(
                    data.getSourceInventorySectionId(),
                    data.getDragSourceInventorySectionId());
            Integer sourceGridIndex = sourceSectionId == null
                    ? null
                    : firstNonNull(data.getSourceItemGridIndex(), data.getDragSourceItemGridIndex());
            GridType sourceGrid = resolveSourceGrid(sourceSectionId, sourceGridIndex);
            if (sourceGrid == null) {
                sourceGrid = inferSourceGrid(data, targetGrid, inventory, machineContainer);
            }
            Integer sourceSlotId = firstNonNull(data.getSourceSlotId(), data.getDragSourceSlotId());
            DragSnapshot recentSource = getRecentDragSource();
            if (recentSource != null) {
                boolean useRecent = sourceGrid == null || sourceSlotId == null;
                if (!useRecent && sourceGrid == GridType.PLAYER) {
                    SlotRef ref = resolvePlayerSlot(inventory, sourceSlotId);
                    ItemStack stack = ref == null ? null : ref.container.getItemStack(ref.slot);
                    String eventItemId = resolveEventItemId(data);
                    boolean mismatch = stack == null
                            || ItemStack.isEmpty(stack)
                            || (eventItemId != null && !eventItemId.equalsIgnoreCase(stack.getItemId()));
                    if (mismatch) {
                        useRecent = true;
                    }
                }
                if (useRecent) {
                    sourceGrid = recentSource.grid;
                    sourceSlotId = recentSource.slotId;
                }
            }
            if (sourceGrid == null) {
                String itemId = resolveEventItemId(data);
                if (itemId != null
                        && findMatchingPlayerSlot(inventory, itemId, data.getItemStackQuantity()) != null) {
                    sourceGrid = GridType.PLAYER;
                } else {
                    return;
                }
            }

            String eventItemId = resolveEventItemId(data);
            long now = System.currentTimeMillis();
            if (targetGrid == GridType.INPUT
                    && sourceGrid == GridType.INPUT
                    && eventItemId != null
                    && eventItemId.equalsIgnoreCase(lastInputToInventoryItemId)
                    && (now - lastInputToInventoryMs) < INPUT_DROP_SUPPRESS_MS) {
                return;
            }
            if (targetGrid == GridType.PLAYER
                    && sourceGrid == GridType.INPUT
                    && eventItemId != null
                    && eventItemId.equalsIgnoreCase(lastInputDropItemId)
                    && (now - lastInputDropMs) < INPUT_DROP_SUPPRESS_MS) {
                return;
            }

            sourceGrid = reconcileSourceGrid(sourceGrid, data, machineContainer);
            if (sourceGrid == GridType.OUTPUT && sourceSlotId != null && sourceSlotId >= getOutputSlotCount()) {
                sourceGrid = GridType.PLAYER;
            }

            Integer targetSlotIndex = data.getSlotIndex();
            if (targetSlotIndex == null && targetGrid == GridType.INPUT) {
                targetSlotIndex = 0;
            }
            if (targetSlotIndex == null) {
                return;
            }
            if (sourceGrid == targetGrid && sourceSlotId != null && sourceSlotId.equals(targetSlotIndex)) {
                return;
            }

            if (targetGrid == GridType.INPUT && sourceGrid == GridType.OUTPUT) {
                ItemStack outputAtIndex = machineContainer == null || sourceSlotId == null
                        ? null
                        : getOutputStack(machineContainer, sourceSlotId);
                String itemId = firstNonEmpty(data.getItemStackId(), data.getDragItemStackId());
                if (outputAtIndex == null
                        || ItemStack.isEmpty(outputAtIndex)
                        || (itemId != null && !itemId.equalsIgnoreCase(outputAtIndex.getItemId()))
                        || itemId == null) {
                    sourceGrid = GridType.PLAYER;
                }
            }

            if (!canMoveBetween(sourceGrid, targetGrid)) {
                return;
            }

            if (targetGrid == GridType.INPUT && sourceGrid != GridType.INPUT) {
                sourceGrid = GridType.PLAYER;
                sourceSlotId = null;
            }
            if (targetGrid == GridType.PLAYER && sourceGrid == GridType.INPUT && eventItemId != null) {
                lastInputToInventoryMs = now;
                lastInputToInventoryItemId = eventItemId;
            }

            PlayerIndexMode playerIndexMode = sourceGrid == GridType.PLAYER
                    ? resolvePlayerIndexMode(inventory, sourceSlotId, eventItemId)
                    : PlayerIndexMode.COMBINED;
            SlotRef sourceRef = null;
            if (sourceGrid == GridType.PLAYER) {
                sourceRef = resolvePlayerSourceRef(inventory, sourceSlotId, data, playerIndexMode);
                if (sourceRef != null && sourceSlotId == null) {
                    sourceSlotId = resolvePlayerGridIndex(inventory, sourceRef);
                }
            } else if (sourceSlotId != null) {
                sourceRef = resolveSlotRef(
                        sourceGrid,
                        sourceSlotId,
                        inventory,
                        machineContainer,
                        PlayerIndexMode.COMBINED);
            }
            SlotRef targetRef = resolveSlotRef(
                    targetGrid,
                    targetSlotIndex,
                    inventory,
                    machineContainer,
                    playerIndexMode);
            if (sourceRef == null || targetRef == null) {
                return;
            }

            ItemStack sourceStack = sourceRef.container.getItemStack(sourceRef.slot);
            if ((sourceStack == null || ItemStack.isEmpty(sourceStack))
                    && sourceGrid == GridType.OUTPUT
                    && sourceSlotId != null) {
                SlotRef playerFallback = resolvePlayerSlot(inventory, sourceSlotId);
                if (playerFallback != null) {
                    ItemStack fallbackStack = playerFallback.container.getItemStack(playerFallback.slot);
                    if (fallbackStack != null && !ItemStack.isEmpty(fallbackStack)) {
                        sourceGrid = GridType.PLAYER;
                        sourceRef = playerFallback;
                        sourceStack = fallbackStack;
                    }
                }
            }
            if (sourceGrid == GridType.PLAYER) {
                boolean missingStack = sourceStack == null || ItemStack.isEmpty(sourceStack);
                boolean mismatch = !missingStack && eventItemId != null
                        && !eventItemId.equalsIgnoreCase(sourceStack.getItemId());
                if (missingStack || mismatch) {
                    Integer desiredQty = data.getItemStackQuantity();
                    SlotRef fallback = findMatchingPlayerSlot(inventory, eventItemId, desiredQty);
                    if (fallback == null && desiredQty != null) {
                        fallback = findMatchingPlayerSlot(inventory, eventItemId, null);
                    }
                    if (fallback != null) {
                        sourceRef = fallback;
                        sourceStack = fallback.container.getItemStack(fallback.slot);
                    }
                }
            }
            if (sourceStack == null || ItemStack.isEmpty(sourceStack)) {
                return;
            }

            int quantity = sourceStack.getQuantity();
            Integer eventQty = data.getItemStackQuantity();
            if (eventQty != null && eventQty > 0 && eventQty < quantity) {
                quantity = eventQty;
            }

            if (sourceSlotId != null
                    && isDuplicateDrag(sourceGrid, sourceSlotId, targetGrid, targetSlotIndex, sourceStack, quantity)) {
                return;
            }

            MoveTransaction<?> move = sourceRef.container.moveItemStackFromSlotToSlot(
                    sourceRef.slot,
                    quantity,
                    targetRef.container,
                    targetRef.slot);
            if (move != null && move.succeeded()) {
                MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
                if (targetGrid == GridType.INPUT) {
                    ItemStack targetAfter = targetRef.container.getItemStack(targetRef.slot);
                    boolean ok = stackMatches(targetAfter, eventItemId);
                    lastInputDropMs = System.currentTimeMillis();
                    lastInputDropItemId = eventItemId;
                    if (!ok) {
                        if (tryManualTransfer(sourceRef, targetRef, sourceStack, quantity)) {
                            updateSent = refreshSlots(store);
                            return;
                        }
                    }
                }
                updateSent = refreshSlots(store);
                return;
            }

            if ((sourceGrid == GridType.INPUT && targetGrid == GridType.PLAYER)
                    || (targetGrid == GridType.INPUT && sourceGrid == GridType.PLAYER)) {
                boolean transferred = tryManualTransfer(sourceRef, targetRef, sourceStack, quantity);
                if (transferred) {
                    MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
                    if (targetGrid == GridType.INPUT) {
                        lastInputDropMs = System.currentTimeMillis();
                        lastInputDropItemId = eventItemId;
                    }
                    updateSent = refreshSlots(store);
                    return;
                }
            }

            ItemStack targetStack = targetRef.container.getItemStack(targetRef.slot);
            if (targetStack != null && !ItemStack.isEmpty(targetStack)
                    && canSwapBetween(sourceGrid, targetGrid)) {
                ListTransaction<MoveTransaction<SlotTransaction>> swap =
                        sourceRef.container.swapItems(
                                sourceRef.slot,
                                targetRef.container,
                                targetRef.slot,
                                (short) 1);
                if (swap != null && swap.succeeded()) {
                    MachineItemAccess.markContainerDirty(world, pos.getX(), pos.getY(), pos.getZ());
                    updateSent = refreshSlots(store);
                }
            }
        } finally {
            if (!updateSent) {
                sendUpdate(new UICommandBuilder());
            }
        }
    }

    private boolean tryManualTransfer(
            SlotRef sourceRef,
            SlotRef targetRef,
            ItemStack sourceStack,
            int quantity) {
        if (sourceRef == null || targetRef == null || sourceStack == null || ItemStack.isEmpty(sourceStack)) {
            return false;
        }
        ItemStack moveStack = new ItemStack(
                sourceStack.getItemId(),
                quantity,
                sourceStack.getMetadata());
        if (!targetRef.container.canAddItemStackToSlot(targetRef.slot, moveStack, false, false)) {
            return false;
        }
        ItemStackSlotTransaction addTx = targetRef.container.addItemStackToSlot(targetRef.slot, moveStack);
        if (addTx == null || !addTx.succeeded()) {
            return false;
        }
        ItemStackSlotTransaction removeTx = sourceRef.container.removeItemStackFromSlot(sourceRef.slot, quantity);
        if (removeTx == null || !removeTx.succeeded()) {
            targetRef.container.removeItemStackFromSlot(targetRef.slot, moveStack, quantity, false, false);
            return false;
        }
        return true;
    }

    private boolean isDuplicateDrag(
            GridType sourceGrid,
            int sourceSlot,
            GridType targetGrid,
            int targetSlot,
            ItemStack stack,
            int quantity) {
        String itemId = stack == null || stack.getItemId() == null
                ? ""
                : stack.getItemId().toLowerCase(Locale.ROOT);
        String key = sourceGrid
                + ":"
                + sourceSlot
                + "->"
                + targetGrid
                + ":"
                + targetSlot
                + ":"
                + itemId
                + ":"
                + quantity;
        long now = System.currentTimeMillis();
        if (key.equals(lastDragKey) && now - lastDragMs < DRAG_DEDUP_WINDOW_MS) {
            return true;
        }
        lastDragKey = key;
        lastDragMs = now;
        return false;
    }

    private boolean canMoveBetween(GridType source, GridType target) {
        if (target == GridType.OUTPUT && source != GridType.OUTPUT) {
            return false;
        }
        if (target == GridType.INPUT && source == GridType.OUTPUT) {
            return false;
        }
        return true;
    }

    private boolean canSwapBetween(GridType source, GridType target) {
        if (source == GridType.OUTPUT && target != GridType.OUTPUT) {
            return false;
        }
        if (target == GridType.OUTPUT && source != GridType.OUTPUT) {
            return false;
        }
        return true;
    }

    private String actionForTarget(GridType gridType) {
        if (gridType == GridType.INPUT) {
            return ACTION_INPUT_DROP;
        }
        if (gridType == GridType.OUTPUT) {
            return ACTION_OUTPUT_DROP;
        }
        if (gridType == GridType.PLAYER) {
            return ACTION_INVENTORY_DROP;
        }
        return null;
    }

    private String gridSectionId(GridType gridType) {
        if (gridType == GridType.INPUT) {
            return "#InputGrid";
        }
        if (gridType == GridType.OUTPUT) {
            return "#OutputGrid";
        }
        if (gridType == GridType.PLAYER) {
            return "#PlayerInventoryGrid";
        }
        return null;
    }

    private Integer gridIndexFor(GridType gridType) {
        if (gridType == GridType.INPUT) {
            return GRID_INDEX_INPUT;
        }
        if (gridType == GridType.OUTPUT) {
            return GRID_INDEX_OUTPUT;
        }
        if (gridType == GridType.PLAYER) {
            return GRID_INDEX_PLAYER;
        }
        return null;
    }

    private GridType resolveTargetGrid(String action) {
        if (action == null) {
            return null;
        }
        if (ACTION_INPUT_DROP.equalsIgnoreCase(action)) {
            return GridType.INPUT;
        }
        if (ACTION_OUTPUT_DROP.equalsIgnoreCase(action)) {
            return GridType.OUTPUT;
        }
        if (ACTION_INVENTORY_DROP.equalsIgnoreCase(action)) {
            return GridType.PLAYER;
        }
        return null;
    }

    private GridType resolveSourceGrid(String sectionId, Integer gridIndex) {
        if (sectionId == null) {
            return null;
        }
        GridType fromIndex = gridIndex == null ? null : resolveGridIndex(gridIndex);
        if (fromIndex != null) {
            return fromIndex;
        }
        String normalized = sectionId.replace("#", "").trim().toLowerCase(Locale.ROOT);
        if (normalized.contains("input")) {
            return GridType.INPUT;
        }
        if (normalized.contains("output")) {
            return GridType.OUTPUT;
        }
        if (normalized.contains("inventory") || normalized.contains("player") || normalized.contains("hotbar")) {
            return GridType.PLAYER;
        }
        return null;
    }

    private GridType reconcileSourceGrid(
            GridType sourceGrid,
            MachineUiEvent data,
            ItemContainer machineContainer) {
        if (sourceGrid == null || data == null || machineContainer == null || sourceGrid == GridType.PLAYER) {
            return sourceGrid;
        }
        String itemId = firstNonEmpty(data.getItemStackId(), data.getDragItemStackId());
        if (itemId == null) {
            return sourceGrid;
        }

        if (sourceGrid == GridType.OUTPUT) {
            Integer sourceSlotId = firstNonNull(data.getSourceSlotId(), data.getDragSourceSlotId());
            if (sourceSlotId != null && sourceSlotId >= 0 && sourceSlotId < getOutputSlotCount()) {
                ItemStack outputAtSlot = getOutputStack(machineContainer, sourceSlotId);
                if (!stackMatches(outputAtSlot, itemId)) {
                    return GridType.PLAYER;
                }
            } else if (!matchesAnyOutput(machineContainer, itemId)) {
                return GridType.PLAYER;
            }
        }

        boolean matchesInput = matchesAnyInput(machineContainer, itemId);
        boolean matchesOutput = matchesAnyOutput(machineContainer, itemId);

        if (matchesOutput && !matchesInput) {
            return GridType.OUTPUT;
        }
        if (matchesInput && !matchesOutput) {
            return GridType.INPUT;
        }
        return sourceGrid;
    }

    private boolean matchesAnyOutput(ItemContainer container, String itemId) {
        if (container == null || itemId == null) {
            return false;
        }
        short outputStart = getOutputSlotStart();
        short outputEnd = getOutputSlotEnd();
        if (container.getCapacity() <= outputStart) {
            return false;
        }
        for (short slot = outputStart; slot <= outputEnd && slot < container.getCapacity(); slot++) {
            if (stackMatches(container.getItemStack(slot), itemId)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesAnyInput(ItemContainer container, String itemId) {
        if (container == null || itemId == null) {
            return false;
        }
        short inputStart = getInputSlotStart();
        int inputCount = getInputSlotCount();
        if (container.getCapacity() < inputStart + inputCount) {
            return false;
        }
        for (short slot = inputStart; slot < inputStart + inputCount && slot < container.getCapacity(); slot++) {
            if (stackMatches(container.getItemStack(slot), itemId)) {
                return true;
            }
        }
        return false;
    }

    /** Checks whether a nonempty stack has the specified item ID (case-insensitive). */
    protected boolean stackMatches(ItemStack stack, String itemId) {
        if (stack == null || ItemStack.isEmpty(stack) || itemId == null) {
            return false;
        }
        return itemId.equalsIgnoreCase(stack.getItemId());
    }

    private GridType resolveGridFromTarget(String target) {
        if (target == null) {
            return null;
        }
        String normalized = target.replace("#", "").trim().toLowerCase(Locale.ROOT);
        if (normalized.contains("inputgrid")) {
            return GridType.INPUT;
        }
        if (normalized.contains("outputgrid")) {
            return GridType.OUTPUT;
        }
        if (normalized.contains("playerinventorygrid") || normalized.contains("inventory")) {
            return GridType.PLAYER;
        }
        return null;
    }

    private void captureDragSource(MachineUiEvent data) {
        if (data == null) {
            return;
        }
        GridType grid = resolveSourceGrid(data.getDragSourceInventorySectionId(), data.getDragSourceItemGridIndex());
        if (grid == null) {
            grid = resolveSourceGrid(data.getSourceInventorySectionId(), data.getSourceItemGridIndex());
        }
        if (grid == null) {
            grid = resolveGridFromTarget(data.getTarget());
        }

        Integer slotId = firstNonNull(
                data.getDragSourceSlotId(),
                data.getSourceSlotId(),
                data.getSlotIndex());
        if (grid == null || slotId == null) {
            return;
        }

        String itemId = firstNonEmpty(data.getDragItemStackId(), data.getItemStackId());
        Integer quantity = firstNonNull(data.getDragItemStackQuantity(), data.getItemStackQuantity());
        lastDragSource = new DragSnapshot(
                grid,
                slotId,
                itemId,
                quantity == null ? 0 : quantity,
                System.currentTimeMillis());
    }

    private void captureClickSource(GridType grid, MachineUiEvent data) {
        if (data == null || grid == null) {
            return;
        }
        Integer slotId = data.getSlotIndex();
        if (slotId == null) {
            return;
        }
        String itemId = firstNonEmpty(data.getItemStackId(), data.getDragItemStackId());
        Integer quantity = firstNonNull(data.getItemStackQuantity(), data.getDragItemStackQuantity());
        lastDragSource = new DragSnapshot(
                grid,
                slotId,
                itemId,
                quantity == null ? 0 : quantity,
                System.currentTimeMillis());
    }

    private DragSnapshot getRecentDragSource() {
        if (lastDragSource == null) {
            return null;
        }
        if (System.currentTimeMillis() - lastDragSource.timestampMs > DRAG_SOURCE_WINDOW_MS) {
            return null;
        }
        return lastDragSource;
    }

    private DragSnapshot getActiveClickCursor() {
        if (clickCursor == null) {
            return null;
        }
        if (System.currentTimeMillis() - clickCursor.timestampMs > CLICK_CURSOR_TIMEOUT_MS) {
            clickCursor = null;
            return null;
        }
        return clickCursor;
    }

    private static Integer firstNonNull(Integer first, Integer second, Integer third) {
        if (first != null) {
            return first;
        }
        if (second != null) {
            return second;
        }
        return third;
    }

    private static Integer firstNonNull(Integer first, Integer second) {
        return first != null ? first : second;
    }

    private static String firstNonEmpty(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        if (second != null && !second.isBlank()) {
            return second;
        }
        return null;
    }

    private String resolveEventItemId(MachineUiEvent data) {
        if (data == null) {
            return null;
        }
        String itemId = firstNonEmpty(data.getItemStackId(), data.getDragItemStackId());
        if (itemId == null && lastDragSource != null) {
            itemId = lastDragSource.itemId;
        }
        return itemId;
    }

    private SlotRef resolvePlayerSourceRef(
            Inventory inventory,
            Integer sourceSlotId,
            MachineUiEvent data,
            PlayerIndexMode playerIndexMode) {
        String itemId = resolveEventItemId(data);
        Integer desiredQty = data == null ? null : data.getItemStackQuantity();

        if (sourceSlotId != null) {
            SlotRef ref = resolvePlayerSlotByMode(inventory, sourceSlotId, playerIndexMode);
            if (ref != null) {
                ItemStack stack = ref.container.getItemStack(ref.slot);
                if (stack != null && !ItemStack.isEmpty(stack)
                        && (itemId == null || itemId.equalsIgnoreCase(stack.getItemId()))) {
                    return ref;
                }
            }
            if (itemId != null) {
                SlotRef storageRef = resolvePlayerSlotStorageOnly(inventory, sourceSlotId);
                if (storageRef != null) {
                    ItemStack stack = storageRef.container.getItemStack(storageRef.slot);
                    if (stack != null && !ItemStack.isEmpty(stack)
                            && itemId.equalsIgnoreCase(stack.getItemId())) {
                        return storageRef;
                    }
                }
                SlotRef hotbarRef = resolvePlayerSlotHotbarOnly(inventory, sourceSlotId);
                if (hotbarRef != null) {
                    ItemStack stack = hotbarRef.container.getItemStack(hotbarRef.slot);
                    if (stack != null && !ItemStack.isEmpty(stack)
                            && itemId.equalsIgnoreCase(stack.getItemId())) {
                        return hotbarRef;
                    }
                }
            }
        }

        if (lastDragSource != null && lastDragSource.grid == GridType.PLAYER) {
            SlotRef recent = resolvePlayerSlotByMode(inventory, lastDragSource.slotId, playerIndexMode);
            if (recent != null) {
                ItemStack stack = recent.container.getItemStack(recent.slot);
                if (stack != null && !ItemStack.isEmpty(stack)
                        && (itemId == null || itemId.equalsIgnoreCase(stack.getItemId()))) {
                    return recent;
                }
            }
        }

        if (itemId != null) {
            SlotRef match = findMatchingPlayerSlot(inventory, itemId, desiredQty);
            if (match == null && desiredQty != null) {
                match = findMatchingPlayerSlot(inventory, itemId, null);
            }
            return match;
        }
        return null;
    }

    private SlotRef findMatchingPlayerSlot(Inventory inventory, String itemId, Integer desiredQty) {
        if (inventory == null || itemId == null) {
            return null;
        }
        int qty = desiredQty == null || desiredQty <= 0 ? 1 : desiredQty;
        ItemContainer hotbar = inventory.getHotbar();
        if (hotbar != null) {
            SlotRef ref = findMatchingSlotInContainer(hotbar, itemId, qty);
            if (ref != null) {
                return ref;
            }
        }
        ItemContainer storage = inventory.getStorage();
        if (storage != null) {
            return findMatchingSlotInContainer(storage, itemId, qty);
        }
        return null;
    }

    private SlotRef findMatchingSlotInContainer(ItemContainer container, String itemId, int minQty) {
        if (container == null || itemId == null) {
            return null;
        }
        short capacity = container.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = container.getItemStack(slot);
            if (stack == null || ItemStack.isEmpty(stack)) {
                continue;
            }
            if (itemId.equalsIgnoreCase(stack.getItemId()) && stack.getQuantity() >= minQty) {
                return new SlotRef(container, slot);
            }
        }
        return null;
    }

    private GridType inferSourceGrid(
            MachineUiEvent data,
            GridType targetGrid,
            Inventory inventory,
            ItemContainer machineContainer) {
        if (data == null) {
            return null;
        }
        Integer sourceSlotId = firstNonNull(data.getSourceSlotId(), data.getDragSourceSlotId());
        if (sourceSlotId == null) {
            return null;
        }
        if (targetGrid != GridType.PLAYER) {
            return GridType.PLAYER;
        }

        String itemId = firstNonEmpty(data.getItemStackId(), data.getDragItemStackId());
        if (itemId != null && inventory != null) {
            SlotRef playerSlot = resolvePlayerSlot(inventory, sourceSlotId);
            if (playerSlot != null && stackMatches(slotRefStack(playerSlot), itemId)) {
                return GridType.PLAYER;
            }
        }

        if (itemId != null && machineContainer != null) {
            if (matchesAnyInput(machineContainer, itemId)) {
                return GridType.INPUT;
            }
            if (matchesAnyOutput(machineContainer, itemId)) {
                return GridType.OUTPUT;
            }
        }
        return GridType.PLAYER;
    }

    private GridType resolveGridIndex(int gridIndex) {
        if (gridIndex == GRID_INDEX_RECIPE) {
            return null;
        }
        if (gridIndex == GRID_INDEX_INPUT) {
            return GridType.INPUT;
        }
        if (gridIndex == GRID_INDEX_OUTPUT) {
            return GridType.OUTPUT;
        }
        if (gridIndex == GRID_INDEX_PLAYER) {
            return GridType.PLAYER;
        }
        return null;
    }

    private SlotRef resolveSlotRef(
            GridType gridType,
            int slotIndex,
            Inventory inventory,
            ItemContainer machineContainer,
            PlayerIndexMode playerIndexMode) {
        if (gridType == GridType.INPUT) {
            if (machineContainer == null || slotIndex < 0 || slotIndex >= getInputSlotCount()) {
                return null;
            }
            short inputSlot = (short) (getInputSlotStart() + slotIndex);
            return new SlotRef(machineContainer, inputSlot);
        }
        if (gridType == GridType.OUTPUT) {
            if (machineContainer == null || slotIndex < 0 || slotIndex >= getOutputSlotCount()) {
                return null;
            }
            short outputSlot = (short) (getOutputSlotStart() + slotIndex);
            return new SlotRef(machineContainer, outputSlot);
        }
        if (gridType == GridType.PLAYER) {
            return resolvePlayerSlotByMode(inventory, slotIndex, playerIndexMode);
        }
        return null;
    }

    private SlotRef resolvePlayerSlot(Inventory inventory, int gridIndex) {
        if (gridIndex < 0 || inventory == null) {
            return null;
        }
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        int hotbarCapacity = hotbar == null ? 0 : hotbar.getCapacity();
        if (hotbar != null && gridIndex < hotbarCapacity) {
            return new SlotRef(hotbar, (short) gridIndex);
        }
        int storageIndex = gridIndex - hotbarCapacity;
        if (storage != null && storageIndex >= 0 && storageIndex < storage.getCapacity()) {
            return new SlotRef(storage, (short) storageIndex);
        }
        return null;
    }

    private SlotRef resolvePlayerSlotHotbarOnly(Inventory inventory, int gridIndex) {
        if (gridIndex < 0 || inventory == null) {
            return null;
        }
        ItemContainer hotbar = inventory.getHotbar();
        if (hotbar != null && gridIndex < hotbar.getCapacity()) {
            return new SlotRef(hotbar, (short) gridIndex);
        }
        return null;
    }

    private SlotRef resolvePlayerSlotStorageOnly(Inventory inventory, int gridIndex) {
        if (gridIndex < 0 || inventory == null) {
            return null;
        }
        ItemContainer storage = inventory.getStorage();
        if (storage != null && gridIndex < storage.getCapacity()) {
            return new SlotRef(storage, (short) gridIndex);
        }
        return null;
    }

    private SlotRef resolvePlayerSlotByMode(
            Inventory inventory,
            int gridIndex,
            PlayerIndexMode mode) {
        if (mode == PlayerIndexMode.STORAGE_ONLY) {
            return resolvePlayerSlotStorageOnly(inventory, gridIndex);
        }
        if (mode == PlayerIndexMode.HOTBAR_ONLY) {
            return resolvePlayerSlotHotbarOnly(inventory, gridIndex);
        }
        SlotRef ref = resolvePlayerSlot(inventory, gridIndex);
        if (ref == null) {
            ref = resolvePlayerSlotStorageOnly(inventory, gridIndex);
        }
        if (ref == null) {
            ref = resolvePlayerSlotHotbarOnly(inventory, gridIndex);
        }
        return ref;
    }

    private PlayerIndexMode resolvePlayerIndexMode(
            Inventory inventory,
            Integer slotIndex,
            String itemId) {
        if (inventory == null || slotIndex == null || itemId == null) {
            return PlayerIndexMode.COMBINED;
        }
        if (stackMatches(slotRefStack(resolvePlayerSlot(inventory, slotIndex)), itemId)) {
            return PlayerIndexMode.COMBINED;
        }
        if (stackMatches(slotRefStack(resolvePlayerSlotStorageOnly(inventory, slotIndex)), itemId)) {
            return PlayerIndexMode.STORAGE_ONLY;
        }
        if (stackMatches(slotRefStack(resolvePlayerSlotHotbarOnly(inventory, slotIndex)), itemId)) {
            return PlayerIndexMode.HOTBAR_ONLY;
        }
        return PlayerIndexMode.COMBINED;
    }

    private ItemStack slotRefStack(SlotRef ref) {
        if (ref == null || ref.container == null) {
            return null;
        }
        return ref.container.getItemStack(ref.slot);
    }

    private Integer resolvePlayerGridIndex(Inventory inventory, SlotRef slotRef) {
        if (inventory == null || slotRef == null || slotRef.container == null) {
            return null;
        }
        ItemContainer hotbar = inventory.getHotbar();
        ItemContainer storage = inventory.getStorage();
        if (hotbar != null && slotRef.container == hotbar) {
            return (int) slotRef.slot;
        }
        int hotbarCapacity = hotbar == null ? 0 : hotbar.getCapacity();
        if (storage != null && slotRef.container == storage) {
            return hotbarCapacity + slotRef.slot;
        }
        return null;
    }

    /** Distinguishes machine input, machine output and player inventory grids. */
    protected enum GridType {
        INPUT,
        OUTPUT,
        PLAYER
    }

    /** Describes how a client-provided player slot index should be interpreted. */
    protected enum PlayerIndexMode {
        COMBINED,
        STORAGE_ONLY,
        HOTBAR_ONLY
    }

    /** Captures source grid, slot, item and timestamp for click or drag reconciliation. */
    protected static final class DragSnapshot {
        public final GridType grid;
        public final int slotId;
        public final String itemId;
        public final int quantity;
        public final long timestampMs;

        public DragSnapshot(GridType grid, int slotId, String itemId, int quantity, long timestampMs) {
            this.grid = grid;
            this.slotId = slotId;
            this.itemId = itemId;
            this.quantity = quantity;
            this.timestampMs = timestampMs;
        }
    }

    /** Identifies a concrete slot in an item container. */
    protected static final class SlotRef {
        public final ItemContainer container;
        public final short slot;

        public SlotRef(ItemContainer container, short slot) {
            this.container = container;
            this.slot = slot;
        }
    }
}
