package me.blockcraft.quicksg.game;

import me.blockcraft.api.item.Items;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class GameItems {

    private final Messages messages;

    public GameItems(Messages messages) {
        this.messages = messages;
    }

    public ItemStack tracker(Player viewer) {
        var localized = PaperLanguage.messages(messages, viewer);
        return Items.of(Material.COMPASS).name(localized.get("item.tracker.name"))
                .lore(localized.get("item.tracker.lore")).build();
    }

    /** Chest loot: the consumable items carry a name and a hint, everything else is a plain stack. */
    public ItemStack loot(Material material, int amount) {
        return switch (material) {
            case ENCHANTED_BOOK -> named(material, amount, "item.level-up");
            case MUSHROOM_STEW -> named(material, amount, "item.heart");
            case CAKE -> named(material, amount, "item.full-food");
            case COMPASS -> named(material, amount, "item.tracker");
            default -> ItemStack.of(material, amount);
        };
    }

    private ItemStack named(Material material, int amount, String key) {
        return Items.of(material, amount)
                .name(messages.clientSelected(key + ".name", " / "))
                .lore(messages.clientSelected(key + ".lore", " / "))
                .build();
    }
}
