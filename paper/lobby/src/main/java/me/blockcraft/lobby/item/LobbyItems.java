package me.blockcraft.lobby.item;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.common.message.Messages;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Optional;
import java.util.function.Supplier;

/** The hotbar; an item built from a {@link MenuIcon} wears the pack's icon once the proxy has said the client has it. */
public final class LobbyItems {

    private static final double HEALTH_SCALE = 6.0;

    private final Messages messages;
    private final Supplier<Optional<ItemStack>> seasonal;

    /** {@code seasonal} is what the season hands out in the fourth slot, if anything. */
    public LobbyItems(Messages messages, Supplier<Optional<ItemStack>> seasonal) {
        this.messages = messages;
        this.seasonal = seasonal;
    }

    public void give(Player player, boolean playersVisible) {
        var inventory = player.getInventory();
        inventory.clear();
        inventory.setItem(LobbyItem.NAVIGATOR.slot(), item(player, LobbyItem.NAVIGATOR, Items.of(Material.COMPASS), "item.navigator"));
        inventory.setItem(LobbyItem.PLAYER_HIDER.slot(), hiderItem(player, playersVisible));
        inventory.setItem(LobbyItem.PROFILE.slot(), item(player, LobbyItem.PROFILE, head(player), "item.profile"));
        inventory.setItem(LobbyItem.FRIENDS.slot(), item(player, LobbyItem.FRIENDS, MenuIcon.TOOL_FRIENDS.item(), "item.friends"));
        seasonal.get().ifPresent(item -> inventory.setItem(LobbyItem.THROW.slot(), item));
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setHealthScale(HEALTH_SCALE);
    }

    public void refreshLanguage(Player player, boolean playersVisible) {
        var inventory = player.getInventory();
        refresh(inventory, LobbyItem.NAVIGATOR, item(player, LobbyItem.NAVIGATOR, Items.of(Material.COMPASS), "item.navigator"));
        refreshHider(player, playersVisible);
        refresh(inventory, LobbyItem.PROFILE, item(player, LobbyItem.PROFILE, head(player), "item.profile"));
        refresh(inventory, LobbyItem.FRIENDS, item(player, LobbyItem.FRIENDS, MenuIcon.TOOL_FRIENDS.item(), "item.friends"));
    }

    private static void refresh(PlayerInventory inventory, LobbyItem item, ItemStack replacement) {
        if (LobbyItem.of(inventory.getItem(item.slot())).filter(item::equals).isPresent()) {
            inventory.setItem(item.slot(), replacement);
        }
    }

    public void refreshHider(Player player, boolean playersVisible) {
        refresh(player.getInventory(), LobbyItem.PLAYER_HIDER, hiderItem(player, playersVisible));
    }

    private ItemStack hiderItem(Player player, boolean playersVisible) {
        var localized = PaperLanguage.messages(messages, player);
        var item = playersVisible
                ? Items.of(Material.LIME_DYE).name(localized.get("item.hider-on"))
                : Items.of(Material.GRAY_DYE).name(localized.get("item.hider-off"));
        return LobbyItem.PLAYER_HIDER.tag(item.lore(localized.get("item.lore")).build());
    }

    /** The real account's skin, so a nicked player still recognises their own head. */
    private static Items.Builder head(Player player) {
        return Items.head(player.getUniqueId(), BlockcraftApi.get().realName(player));
    }

    private ItemStack item(Player player, LobbyItem item, Items.Builder icon, String nameKey) {
        var localized = PaperLanguage.messages(messages, player);
        return item.build(icon.name(localized.get(nameKey)).lore(localized.get("item.lore")));
    }
}
