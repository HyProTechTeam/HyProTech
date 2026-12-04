package HyProTechTeam.ui;

import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;

final class UiItemIds {
    private static final String EMPTY_ITEM_ID = ItemStack.EMPTY.getItemId();

    private UiItemIds() {
    }

    static boolean isEmptyItemId(String itemId) {
        return itemId == null
                || itemId.isEmpty()
                || (EMPTY_ITEM_ID != null && EMPTY_ITEM_ID.equalsIgnoreCase(itemId));
    }

    static String safeItemId(String itemId) {
        return isEmptyItemId(itemId) ? "" : itemId;
    }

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
}
