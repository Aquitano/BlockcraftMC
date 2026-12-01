package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.item.HotbarItem;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The waiting lobby's hotbar, the same in every game: the game's own choices in the first three slots (kits, perks,
 * the vote), the player's stats in the middle, /start for staff and the way back to the hub at the end. A choice
 * that is unavailable, such as a vote that has closed, is left out until {@link #refreshChoices} finds it available
 * again. A game with something to read up on rather than decide puts its guide right of the stats. Every item is
 * named by {@link #prompt}, so a game passes only what its choice does.
 */
public final class LobbyHotbar implements Listener {

    private static final int MAX_CHOICES = 3;
    private static final int STATS_SLOT = 4;
    private static final int GUIDE_SLOT = 5;
    private static final int START_SLOT = 7;
    private static final int HUB_SLOT = 8;

    /** {@code name} says what the choice does, such as "Fraktion wählen"; the hotbar adds how to use it. */
    public record Choice(MenuIcon icon, Function<Player, Component> name, BooleanSupplier available, Consumer<Player> open) {

        public Choice(MenuIcon icon, Component name, Consumer<Player> open) {
            this(icon, ignored -> name, () -> true, open);
        }

        public Choice(MenuIcon icon, Component name, BooleanSupplier available, Consumer<Player> open) {
            this(icon, ignored -> name, available, open);
        }

        public Choice(MenuIcon icon, Function<Player, Component> name, Consumer<Player> open) {
            this(icon, name, () -> true, open);
        }
    }

    enum LobbyItem implements HotbarItem {
        CHOICE,
        SECOND_CHOICE,
        THIRD_CHOICE,
        STATS,
        START,
        HUB,
        GUIDE
    }

    private final Plugin plugin;
    private final List<Choice> choices;
    private final Optional<Choice> guide;
    private final StatsMenus stats;
    private final LobbyCountdown countdown;

    /** At most three {@code choices}, in the order of their slots. */
    public LobbyHotbar(Plugin plugin, List<Choice> choices, StatsMenus stats, LobbyCountdown countdown) {
        this(plugin, choices, Optional.empty(), stats, countdown);
    }

    /** As above, with a {@code guide} that explains the game and decides nothing. */
    public LobbyHotbar(Plugin plugin, List<Choice> choices, Optional<Choice> guide, StatsMenus stats, LobbyCountdown countdown) {
        if (choices.size() > MAX_CHOICES) {
            throw new IllegalArgumentException("The lobby hotbar has room for three choices, not " + choices.size());
        }
        this.plugin = plugin;
        this.choices = List.copyOf(choices);
        this.guide = guide;
        this.stats = stats;
        this.countdown = countdown;
    }

    public void give(Player player) {
        var inventory = player.getInventory();
        refreshChoices(player);
        inventory.setItem(STATS_SLOT, LobbyItem.STATS.build(
                MenuIcon.TOOL_PROFILE.mark(Items.head(player.getUniqueId(), BlockcraftApi.get().realName(player)))
                        .name(name(player, LobbyItem.STATS))));
        guide.ifPresent(shown -> inventory.setItem(GUIDE_SLOT, LobbyItem.GUIDE.build(shown.icon().item().name(name(player, LobbyItem.GUIDE)))));
        if (player.hasPermission(GamePermissions.START)) {
            inventory.setItem(START_SLOT, LobbyItem.START.build(MenuIcon.START.item().name(name(player, LobbyItem.START))));
        }
        giveHub(player);
    }

    /** Only the way back to the hub, for a game whose players wait for the restart in its lobby. */
    public void giveHub(Player player) {
        player.getInventory().setItem(HUB_SLOT, LobbyItem.HUB.build(
                MenuIcon.TOOL_HOME.item().name(name(player, LobbyItem.HUB))));
    }

    /** A hotbar item's name: the click that uses it, then {@code action}, what that does. */
    public static Component prompt(Component action) {
        return BlockcraftApi.get().messages().get("hotbar.prompt", Placeholder.component("action", action));
    }

    public static Component prompt(Player viewer, Component action) {
        return PaperLanguage.messages(BlockcraftApi.get().messages(), viewer).get("hotbar.prompt",
                Placeholder.component("action", action));
    }

    /** Puts the choices that are available into their slots and takes the others away. */
    public void refreshChoices(Player player) {
        for (int slot = 0; slot < choices.size(); slot++) {
            var choice = choices.get(slot);
            var item = LobbyItem.values()[slot];
            player.getInventory().setItem(slot, choice.available().getAsBoolean()
                    ? item.build(choice.icon().item().name(name(player, item)))
                    : null);
        }
    }

    private Component name(Player player, LobbyItem item) {
        var messages = PaperLanguage.messages(BlockcraftApi.get().messages(), player);
        var action = switch (item) {
            case CHOICE, SECOND_CHOICE, THIRD_CHOICE -> choices.get(item.ordinal()).name().apply(player);
            case GUIDE -> guide.orElseThrow().name().apply(player);
            case STATS -> messages.get("hotbar.stats");
            case START -> messages.get("hotbar.start");
            case HUB -> messages.get("hotbar.hub");
        };
        return messages.get("hotbar.prompt", Placeholder.component("action", action));
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        refreshNames(event.getPlayer());
    }

    @EventHandler
    public void onSettingChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) refreshNames(event.getPlayer());
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        Tasks.sync(plugin, () -> refreshNames(event.getPlayer()));
    }

    private void refreshNames(Player player) {
        if (!player.isOnline()) return;
        var inventory = player.getInventory();
        for (int slot = 0; slot <= HUB_SLOT; slot++) {
            var stack = inventory.getItem(slot);
            var item = HotbarItem.of(stack, LobbyItem.class);
            if (item.isPresent()) {
                var button = item.get();
                if (button.ordinal() < MAX_CHOICES && button.ordinal() >= choices.size() || button == LobbyItem.GUIDE && guide.isEmpty()) continue;
                inventory.setItem(slot, Items.of(stack).name(name(player, button)).build());
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) {
            return;
        }
        var player = event.getPlayer();
        HotbarItem.of(event.getItem(), LobbyItem.class).ifPresent(item -> {
            event.setCancelled(true);
            use(player, item);
        });
    }

    /** A client aiming at furniture's hitbox reports only that hitbox and never the item, so it needs its own route. */
    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Interaction)) {
            return;
        }
        var player = event.getPlayer();
        HotbarItem.of(player.getInventory().getItemInMainHand(), LobbyItem.class).ifPresent(item -> {
            event.setCancelled(true);
            use(player, item);
        });
    }

    private void use(Player player, LobbyItem item) {
        switch (item) {
            case CHOICE, SECOND_CHOICE, THIRD_CHOICE -> open(player, choices.get(item.ordinal()));
            case STATS -> stats.open(player);
            case GUIDE -> guide.ifPresent(shown -> open(player, shown));
            case START -> {
                if (player.hasPermission(GamePermissions.START)) {
                    countdown.forceStart(player);
                }
            }
            case HUB -> ProxyMessaging.hub(plugin, player);
        }
    }

    private static void open(Player player, Choice choice) {
        if (choice.available().getAsBoolean()) {
            choice.open().accept(player);
        }
    }
}
