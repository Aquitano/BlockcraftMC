package me.blockcraft.lobby.menu;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.common.network.GroupStatus;
import me.blockcraft.lobby.LobbyPermissions;
import me.blockcraft.lobby.config.LobbyLocation;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class NavigatorMenu extends Menu {

    private enum Page {
        GAMES("title", "plaque", 4, '\ue001', Map.of(
                2, LobbyLocation.QSG, 3, LobbyLocation.RUSH, 5, LobbyLocation.BEDWARS, 6, LobbyLocation.SKYWARS,
                11, LobbyLocation.KNOCKBACKFFA, 12, LobbyLocation.CORES, 13, LobbyLocation.TTT,
                14, LobbyLocation.ENDERGAMES, 15, LobbyLocation.ZOMBIES)),
        DUELS("duels-title", "duels-plaque", 3, '\ue003', Map.of(3, LobbyLocation.DUELL, 5, LobbyLocation.MLGRUSH)),
        TESTS("tests", "tests-plaque", 3, '\ue003', Map.of(3, LobbyLocation.STERNENFRONT, 5, LobbyLocation.TTT2));

        final String title;
        final String plaque;
        final int rows;
        final char glyph;
        final Map<Integer, LobbyLocation> games;

        Page(String title, String plaque, int rows, char glyph, Map<Integer, LobbyLocation> games) {
            this.title = title;
            this.plaque = plaque;
            this.rows = rows;
            this.glyph = glyph;
            this.games = games;
        }
    }

    private static final Key SCREEN = Key.key("blockcraft", "navigator/screen");
    private static final Key TITLE = Key.key("blockcraft", "navigator/title");
    private static final Key TOOLTIP = Key.key("blockcraft", "navigator");
    private static final int DUELS_SLOT = 4;
    private static final int JUMP_SLOT = 32;
    private static final int ARCHIVE_SLOT = 33;
    private static final int TEST_PAGE_SLOT = 35;

    private final Menus menus;
    private final Messages messages;
    private final Page page;
    private final boolean preview;

    NavigatorMenu(Menus menus, Player viewer, boolean preview) {
        this(menus, viewer, Page.GAMES, preview);
    }

    private NavigatorMenu(Menus menus, Player viewer, Page page, boolean preview) {
        super(page.rows, PaperLanguage.messages(menus.messages(), viewer).get("navigator." + page.title));
        this.menus = menus;
        this.messages = PaperLanguage.messages(menus.messages(), viewer);
        this.page = page;
        this.preview = preview;
        int first = firstDockButton();
        boolean home = page == Page.GAMES;
        set(first, (home ? MenuIcon.TOOL_CLOSE : MenuIcon.BACK).item()
                .name(PaperLanguage.messages(menus.apiMessages(), viewer).get(home ? "menu.close" : "menu.back")).build());
        set(first + 1, place(MenuIcon.TOOL_SHOP, "shop", "navigator.shop-lore"));
        set(first + 2, place(MenuIcon.TOOL_HOME, "spawn", "navigator.spawn-lore"));
        page.games.forEach((slot, target) -> set(slot, game(target)));
        if (home) {
            set(DUELS_SLOT, place(MenuIcon.DUELL, "duels", "navigator.duels-lore"));
            set(JUMP_SLOT, place(MenuIcon.JUMP, "jump", "navigator.lore"));
            set(ARCHIVE_SLOT, game(LobbyLocation.ARCHIVE));
            if (preview) {
                set(TEST_PAGE_SLOT, place(MenuIcon.PAGE, "tests", "navigator.tests-lore"));
            }
        }
    }

    private int firstDockButton() {
        return (page.rows - 1) * 9 + (page == Page.GAMES ? 2 : 3);
    }

    @Override
    protected Optional<Component> screen() {
        var title = messages.get("navigator." + page.plaque);
        String label = UiFont.capitals(PlainTextComponentSerializer.plainText().serialize(title), UiFont.LABEL_LETTERS);
        int width = UiFont.width(Component.text(label)) + label.length();
        var centred = UiFont.space((176 - width) / 2 - 8)
                .append(Component.text(label).font(TITLE).color(TextColor.color(0xffedc4)));
        return Optional.of(UiFont.overlaid(SCREEN, page == Page.GAMES && preview ? '\ue002' : page.glyph, centred));
    }

    private LobbyLocation destination(int slot) {
        return page == Page.GAMES && slot == ARCHIVE_SLOT ? LobbyLocation.ARCHIVE : page.games.get(slot);
    }

    private Optional<String> group(LobbyLocation game) {
        return Optional.ofNullable(menus.config().navigatorGroups().get(game)).filter(group -> !group.isBlank());
    }

    @Override
    protected Sounds clickSound(int slot, InventoryClickEvent event) {
        var game = destination(slot);
        return game != null && !event.isRightClick() && group(game).isEmpty() ? Sounds.MENU_DENY : Sounds.MENU_CLICK;
    }

    @Override
    protected void stylePackedItem(int slot, ItemStack item) {
        var styled = Items.of(item).tooltipStyle(TOOLTIP);
        var target = destination(slot);
        if (target == null) {
            return;
        }
        String name = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
        styled.name(Component.text(name, TextColor.color(0xffda85), TextDecoration.BOLD));
        var tags = messages.getLines("navigator.tags." + target.key());
        var chips = Component.text();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) chips.append(UiFont.space(3));
            var tag = tags.get(i);
            int width = UiFont.width(tag) + 6;
            var colour = TextColor.color(i == 0 ? 0x59427d : 0x285858);
            chips.append(Component.text("\ue005\ue006".repeat(width)).font(SCREEN).color(colour))
                    .append(UiFont.space(3 - width)).append(UiFont.measured(tag).color(TextColor.color(0xfff5e4))).append(UiFont.space(3));
        }
        var lore = new ArrayList<>(item.getItemMeta().lore());
        lore.set(0, chips.build());
        styled.lore(lore);
    }

    @Override
    protected boolean fillEmptySlots() {
        return false;
    }

    private ItemStack game(LobbyLocation target) {
        String group = menus.config().navigatorGroups().get(target);
        var status = group == null ? GroupStatus.OFFLINE : menus.groups().status(group);
        var lore = new ArrayList<Component>();
        lore.add(Component.join(JoinConfiguration.separator(Component.text(" · ")), messages.getLines("navigator.tags." + target.key())).color(TextColor.color(0xdacfee)));
        lore.add(Component.empty());
        lore.addAll(messages.getLines("navigator.description." + target.key()));
        lore.add(Component.empty());
        var availability = messages.get("navigator.status." + status.availability().name().toLowerCase(Locale.ROOT));
        if (status.maxPlayers() > 0 || status.online() > 0) {
            availability = availability.append(messages.get("navigator.online", Formatter.number("online", status.online())));
        }
        lore.add(availability);
        lore.add(messages.get(status.clickable() ? "navigator.play" : "navigator.retry"));
        if (menus.locations().get(target).isPresent()) {
            lore.add(messages.get("navigator.visit"));
        }
        var icon = switch (target) {
            case TTT, TTT2 -> MenuIcon.STAFF_INFO;
            default -> target.game().orElseThrow();
        };
        return icon.item().name(messages.get("navigator." + target.key())).lore(lore).build();
    }

    private ItemStack place(MenuIcon icon, String key, String loreKey) {
        return icon.item().name(messages.get("navigator." + key)).lore(messages.get(loreKey)).build();
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        if (!event.isLeftClick() && !event.isRightClick()) {
            return;
        }
        boolean preview = player.hasPermission(LobbyPermissions.PREVIEW);
        if (page == Page.TESTS && !preview) {
            menus.openNavigator(player);
            return;
        }
        if (slot == firstDockButton()) {
            if (page == Page.GAMES) close(player);
            else menus.openNavigator(player);
            return;
        }
        if (slot == firstDockButton() + 1) {
            menus.openShop(player);
            return;
        }
        if (slot == firstDockButton() + 2) {
            menus.warp(player, LobbyLocation.SPAWN);
            return;
        }
        if (page == Page.GAMES && slot == DUELS_SLOT) {
            new NavigatorMenu(menus, player, Page.DUELS, preview).open(player);
            return;
        }
        if (page == Page.GAMES && slot == TEST_PAGE_SLOT && preview) {
            new NavigatorMenu(menus, player, Page.TESTS, true).open(player, () -> player.hasPermission(LobbyPermissions.PREVIEW));
            return;
        }
        var game = destination(slot);
        if (game != null) {
            if (event.isRightClick()) {
                menus.warp(player, game);
            } else {
                var group = group(game);
                if (group.isEmpty()) {
                    player.sendMessage(messages.get("navigator.unavailable"));
                    return;
                }
                // The proxy checks availability at the moment of the click, just as it does for /play and signs.
                close(player, closed -> {
                    if (page == Page.TESTS && !closed.hasPermission(LobbyPermissions.PREVIEW)) {
                        menus.openNavigator(closed);
                        return;
                    }
                    ProxyMessaging.play(menus.plugin(), closed, group.get());
                });
            }
            return;
        }
        if (page == Page.GAMES && slot == JUMP_SLOT) {
            menus.warp(player, LobbyLocation.JUMP);
        }
    }
}
