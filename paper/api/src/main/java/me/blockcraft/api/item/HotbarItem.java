package me.blockcraft.api.item;

import me.blockcraft.api.pack.MenuIcon;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Optional;

/**
 * An item a plugin hands out for the player to click, implemented by the plugin's enum of them. It is recognised
 * by a tag in its data, never by its material or name, so the same material from a chest or a kit does nothing; the
 * tag names the enum too, so two enums' {@code STATS} never answer for each other.
 */
public interface HotbarItem {

    NamespacedKey KEY = new NamespacedKey("blockcraft", "hotbar_item");

    String name();

    default ItemStack tag(ItemStack stack) {
        stack.editMeta(meta -> meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id()));
        return stack;
    }

    /** What the item carries under {@link #KEY}, which a client sees in its custom data's {@code PublicBukkitValues}. */
    default String id() {
        return id(this instanceof Enum<?> constant ? constant.getDeclaringClass() : getClass(), name());
    }

    /**
     * The tagged item. Its {@link MenuIcon} reaches the pack through custom_model_data, never as a model set for the
     * holder, because everyone near the holder sees the item in their hand, with or without the pack.
     */
    default ItemStack build(Items.Builder item) {
        return tag(item.build());
    }

    static <T extends Enum<T> & HotbarItem> Optional<T> of(ItemStack stack, Class<T> type) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        String id = stack.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        return Arrays.stream(type.getEnumConstants()).filter(item -> id(type, item.name()).equals(id)).findFirst();
    }

    private static String id(Class<?> type, String name) {
        return type.getName() + "." + name;
    }
}
