package me.blockcraft.api.menu;

import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

final class ProfileStatisticsMenu extends ProfileScreen {

    static final List<Integer> GAME_SLOTS = List.of(0, 3, 6, 9, 13, 18, 21, 24, 27, 31, 36, 39, 42);
    private static final int FOOTER = 45;
    private static final int BACK = 51;

    ProfileStatisticsMenu(Messages messages, Language language, Profiles.Snapshot snapshot, String name, Consumer<Player> back) {
        this(messages, language, snapshot, name, back, 0, Optional.empty());
    }

    private ProfileStatisticsMenu(Messages messages, Language language, Profiles.Snapshot snapshot, String name,
                                  Consumer<Player> back, int page, Optional<Profiles.GameStats> selected) {
        super(messages, language, selected.map(game -> "profile.games." + game.key()).orElse("profile.statistics"),
                "profile.statistics", selected.isPresent() ? '\ue002' : '\ue001');
        Consumer<Player> previous = back;
        if (selected.isPresent()) {
            detail(selected.get(), name);
            previous = player -> new ProfileStatisticsMenu(messages, language, snapshot, name, back, page, Optional.empty()).open(player);
        } else {
            var games = snapshot.games();
            int first = page * GAME_SLOTS.size();
            for (int index = 0; index < GAME_SLOTS.size() && first + index < games.size(); index++) {
                var game = games.get(first + index);
                card(index, game, player -> new ProfileStatisticsMenu(messages, language, snapshot, name, back, page,
                        Optional.of(game)).open(player));
            }
            boolean paged = games.size() > GAME_SLOTS.size();
            long wins = snapshot.wins();
            var winsLabel = plain(messages.get("profile.metrics.wins"));
            var summary = messages.get("profile.stat-value", Placeholder.unparsed("label", winsLabel),
                    Placeholder.unparsed("value", number(wins, paged ? 36 : 55)));
            line(27, 122, fit(plain(summary), paged ? 49 : 85), CREAM);
            area(FOOTER, paged ? 4 : 6, 1);
            info(FOOTER, Items.of(Material.GOLDEN_HELMET).hideAttributes().name(messages.get("profile.total-wins",
                    Placeholder.unparsed("value", numbers.format(wins)))).build());
            if (page > 0) {
                shortcut(49, MenuIcon.PREVIOUS.item().name(messages.get("menu.previous")).build(),
                        player -> new ProfileStatisticsMenu(messages, language, snapshot, name, back, page - 1, Optional.empty()).open(player));
            }
            if (first + GAME_SLOTS.size() < games.size()) {
                shortcut(50, MenuIcon.NEXT.item().name(messages.get("menu.next")).build(),
                        player -> new ProfileStatisticsMenu(messages, language, snapshot, name, back, page + 1, Optional.empty()).open(player));
            }
        }
        control(BACK, 3, Items.of(Material.ARROW).name(messages.get("menu.back")).build(), previous);
        line(130, 122, fit(plain(messages.get("menu.back")), 37), CREAM);
    }

    static int columns(int index) {
        int next = index + 1 < GAME_SLOTS.size() ? GAME_SLOTS.get(index + 1) : FOOTER;
        return next - GAME_SLOTS.get(index);
    }

    private void card(int index, Profiles.GameStats game, Consumer<Player> open) {
        int slot = GAME_SLOTS.get(index);
        int columns = columns(index);
        var title = messages.get("profile.games." + game.key());
        var lore = messages.getLines("profile.stats-lore", game.stats().placeholders());
        shortcut(slot, gameIcon(game.key()).name(title).lore(lore).build(), open);
        control(slot + 1, columns - 1, Items.of(Material.GRAY_STAINED_GLASS_PANE).name(title).lore(lore).build(), open);
        char glyph = (char) (0xe010 + 3 * (slot / 9) + columns - 3);
        sprite(7 + 18 * (slot % 9), glyph, 18 * columns - 1);
        var caption = caption(plain(title), 18 * columns - 21);
        labels.append(UiFont.rowLabel(slot, 19, caption, TextColor.color(PAPER)));
    }

    private void detail(Profiles.GameStats game, String name) {
        var title = messages.get("profile.games." + game.key());
        info(0, gameIcon(game.key()).name(title).build());
        line(29, 32, fit(plain(title), 136), CREAM);
        var stats = game.stats();
        metric(9, "wins", stats.wins(), Material.GOLDEN_HELMET);
        metric(12, "losses", stats.losses(), Material.SHIELD);
        metric(15, "points", stats.points(), Material.NETHER_STAR);
        metric(27, "kills", stats.kills(), Material.IRON_SWORD);
        metric(30, "deaths", stats.deaths(), Material.SKELETON_SKULL);
        if (stats.deaths() == 0) {
            var empty = plain(messages.get("profile.no-ratio"));
            metric(33, "kdr", empty, fit(empty, 47), Material.SPYGLASS);
        } else {
            metric(33, "kdr", Double.parseDouble(stats.kdr()), Material.SPYGLASS);
        }
        area(FOOTER, 6, 1);
        info(FOOTER, Items.of(Material.NAME_TAG).name(messages.get("profile.head", Placeholder.unparsed("player", name))).build());
        line(13, 122, fit(name, 95), CREAM);
    }

    private void metric(int slot, String key, Number value, Material item) {
        metric(slot, key, numbers.format(value), number(value, 47), item);
    }

    private void metric(int slot, String key, String full, String shown, Material material) {
        var label = messages.get("profile.metrics." + key);
        area(slot, 3, 2);
        info(slot, Items.of(material).hideAttributes().name(messages.get("profile.stat-value",
                Placeholder.component("label", label), Placeholder.unparsed("value", full))).build());
        var caption = caption(plain(label), 48);
        labels.append(UiFont.rowLabel(slot, (52 - caption.length() * UiFont.LABEL_ADVANCE) / 2, caption, TextColor.color(0x625141)));
        line(33 + 18 * (slot % 9) - width(shown) / 2, slot < 27 ? 65 : 102, shown, PAPER);
    }

    private static String caption(String text, int pixels) {
        var capitals = UiFont.capitals(text, UiFont.LABEL_LETTERS);
        int letters = pixels / UiFont.LABEL_ADVANCE;
        return capitals.length() > letters ? capitals.substring(0, letters - 1) + "…" : capitals;
    }

    private static Items.Builder gameIcon(String key) {
        return MenuIcon.byKey(key).map(MenuIcon::item)
                .orElseGet(() -> Items.of(key.equals("knockbackffa") ? Material.STICK : Material.WRITABLE_BOOK));
    }
}
