package HyProTechTeam.ui;

import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;

/** Validates item IDs before they are passed to UI item displays. */
final class UiItemIds {
    private static final String EMPTY_ITEM_ID = ItemStack.EMPTY.getItemId();

    private UiItemIds() {
    }

    /** Treats null, empty strings, and the empty-stack ID as empty. */
    static boolean isEmptyItemId(String itemId) {
        return itemId == null
                || itemId.isEmpty()
                || (EMPTY_ITEM_ID != null && EMPTY_ITEM_ID.equalsIgnoreCase(itemId));
    }

    /** Converts an empty item ID to an empty string. */
    static String safeItemId(String itemId) {
        return isEmptyItemId(itemId) ? "" : itemId;
    }

    /** Accepts known non-state item assets and rejects empty or unknown IDs. */
    static boolean isKnownItemId(String itemId) {
        if (isEmptyItemId(itemId)) {
            return false;
        }
        Item item = Item.getAssetMap().getAsset(itemId);
        return item != null && item != Item.UNKNOWN && !item.isState();
    }

    static Message resolveItemDisplayName(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return Message.raw("");
        }
        Item item = Item.getAssetMap().getAsset(itemId);
        if (item != null && item.getTranslationKey() != null && !item.getTranslationKey().isEmpty()) {
            return Message.translation(item.getTranslationKey());
        }
        return Message.raw(formatRequirementName(itemId));
    }

    // TMP solution. Need reform that capital.
    private static String formatRequirementName(String itemId) {
        if (itemId == null) {
            return "";
        }
        String name = itemId;
        String ingotPrefix = "Ingredient_Bar_";
        if (name.startsWith(ingotPrefix)) {
            name = name.substring(ingotPrefix.length()) + " Ingot";
        }
        String hidePrefix = "Ingredient_Hide_";
        if (name.startsWith(hidePrefix)) {
            name = name.substring(hidePrefix.length()) + " Hide";
        }
        String leatherPrefix = "Ingredient_Leather_";
        if (name.startsWith(leatherPrefix)) {
            name = name.substring(leatherPrefix.length()) + " Leather";
        }
        String ingredientPrefix = "Ingredient_";
        if (name.startsWith(ingredientPrefix)) {
            name = name.substring(ingredientPrefix.length());
        }
        return name.replace('_', ' ');
    }
    
    /** Reads an item's stack limit, falling back to 100 for missing or invalid assets. */
    public static int getMaxStack(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return 100;
        }
        Item item = Item.getAssetMap().getAsset(itemId);
        if (item == null || item == Item.UNKNOWN) {
            return 100;
        }
        int max = item.getMaxStack();
        return max > 0 ? max : 100;
    }
}
