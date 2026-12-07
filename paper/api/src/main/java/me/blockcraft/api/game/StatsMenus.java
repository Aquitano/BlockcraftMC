package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.ListMenu;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.elo.EloRating;
import me.blockcraft.common.elo.Season;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A game's stats screens, written with its {@code menu.stats} and {@code menu.global-stats} messages. They open on
 * the viewer's own numbers, each line of the player lore written out in a half row with its number on the right.
 * The toolbar's buttons are written out, since a picture does not say where it leads: one to the top lists, whose
 * entries print the top ten of a stat, and, only while the viewer can see other players, one to a head per player
 * with the numbers everyone sees for them. A ranked game shows each player's rating of the season too.
 */
public final class StatsMenus {

    private static final int ROWS = 2;
    private static final int COLUMNS = 9;
    private static final int HALF_COLUMNS = 4;
    private static final int MOST_LINES = 10;
    private static final int LABEL_INSET = 3;
    private static final int HALF_WIDTH = HALF_COLUMNS * 18 - 2;
    private static final Pattern LEAD = Pattern.compile("^[^\\p{L}\\p{N}]+");
    private static final TextColor NAME = TextColor.color(0x9BAEBD);
    /** A toolbar button's width, and the dark ink its label takes on the yellow one. */
    private static final int BUTTON_WIDTH = 3 * 18 - 2;
    private static final TextColor BUTTON_INK = TextColor.color(0x1B1E26);
    private static final Map<Integer, Stat> CATEGORIES = Map.of(
            0, Stat.WINS,
            2, Stat.DEATHS,
            4, Stat.KILLS,
            6, Stat.LOSSES,
            8, Stat.POINTS);

    private record Loaded(Stats stats, Optional<EloRating> rating) {
    }

    private record Entry(Player player, TagResolver numbers) {
    }

    private final Messages messages;
    private final StatsRepository stats;
    private final TopList topList;
    private final String globalHead;
    private final boolean ranked;
    private final String playerLore;

    private StatsMenus(Messages messages, StatsRepository stats, TopList topList, String globalHead, boolean ranked,
                       String playerLore) {
        this.messages = messages;
        this.stats = stats;
        this.topList = topList;
        this.globalHead = globalHead;
        this.ranked = ranked;
        this.playerLore = playerLore;
    }

    /** {@code globalHead} names the player whose skin the global entry wears. */
    public static StatsMenus of(Messages messages, StatsRepository stats, TopList topList, String globalHead) {
        return of(messages, stats, topList, globalHead, "menu.stats.player-lore");
    }

    public static StatsMenus of(Messages messages, StatsRepository stats, TopList topList, String globalHead,
                                String playerLore) {
        return new StatsMenus(messages, stats, topList, globalHead, false, playerLore);
    }

    /** Lore lines may use the rating's tags as well, {@code <rating>} and {@code <group>}. */
    public static StatsMenus ranked(Messages messages, StatsRepository stats, TopList topList, String globalHead) {
        return new StatsMenus(messages, stats, topList, globalHead, true, "menu.stats.player-lore");
    }

    public void open(Player viewer) {
        List<Player> shown = Stream.concat(Stream.of(viewer), Bukkit.getOnlinePlayers().stream()
                        .filter(player -> !player.equals(viewer) && viewer.canSee(player)))
                .map(Player.class::cast)
                .toList();
        var elo = BlockcraftApi.get().elo();
        var season = ranked ? Optional.of(elo.season()) : Optional.<Season>empty();
        BlockcraftApi.get().playerTasks().latest(viewer,
                () -> {
                    var read = stats.get(shown.stream().map(Player::getUniqueId).toList(), season);
                    return shown.stream().map(player -> read.get(player.getUniqueId())).map(numbers -> new Loaded(numbers.stats(),
                            ranked ? Optional.of(numbers.rating().orElseGet(elo::fresh)) : Optional.empty())).toList();
                },
                loaded -> {
                    var entries = new ArrayList<Entry>();
                    for (int index = 0; index < shown.size(); index++) {
                        entries.add(new Entry(shown.get(index), numbers(viewer, shown.get(index), loaded.get(index))));
                    }
                    new OwnMenu(viewer, PaperLanguage.messages(messages, viewer), entries).open(viewer);
                });
    }

    /** Lines fill the rows under the toolbar two at a time, the left half before the right. */
    static int lineSlot(int index) {
        return (1 + index / 2) * COLUMNS + index % 2 * (COLUMNS - HALF_COLUMNS);
    }

    /** A lore line such as "» Siege: 12" as its name and its value in the label letters, the name cut to leave the value room. */
    static List<String> nameAndValue(String line) {
        var text = LEAD.matcher(line).replaceFirst("").strip();
        int colon = text.lastIndexOf(':');
        var name = UiFont.capitals(colon < 0 ? text : text.substring(0, colon).strip(), UiFont.LABEL_LETTERS);
        var value = colon < 0 ? "" : UiFont.capitals(text.substring(colon + 1).strip(), UiFont.LABEL_LETTERS);
        int room = (HALF_WIDTH - 2 * LABEL_INSET) / UiFont.LABEL_ADVANCE - value.length() - (value.isEmpty() ? 0 : 1);
        if (name.length() > room) {
            name = name.substring(0, Math.max(0, room - 1)) + "…";
        }
        return List.of(name, value);
    }

    /** Another player's numbers as everyone sees them, which for a nicked player are the nick's. */
    private static TagResolver numbers(Player viewer, Player player, Loaded loaded) {
        var api = BlockcraftApi.get();
        boolean own = player.equals(viewer);
        var numbers = TagResolver.builder()
                .resolver(Placeholder.unparsed("player", player.getName()))
                .resolver((own ? loaded.stats() : api.nickStats().stats(player, loaded.stats())).placeholders());
        loaded.rating().ifPresent(rating ->
                numbers.resolver(api.elo().placeholders(own ? rating : api.nickStats().rating(player, rating), PaperLanguage.of(viewer))));
        return numbers.build();
    }

    /** The first entry is the viewer's own; the middle of the toolbar leads to the others when there are any. */
    private final class OwnMenu extends Menu {

        private final Component title;
        private final List<Component> lines;
        private final boolean others;

        private final Messages shared;

        OwnMenu(Player viewer, Messages messages, List<Entry> entries) {
            this(viewer, messages, entries, messages.getLines(playerLore, entries.getFirst().numbers()).stream().limit(MOST_LINES).toList());
        }

        private OwnMenu(Player viewer, Messages messages, List<Entry> entries, List<Component> lines) {
            super(1 + (lines.size() + 1) / 2, messages.get("menu.stats.title"));
            this.title = messages.get("menu.stats.title");
            this.lines = lines;
            this.others = entries.size() > 1;
            this.shared = PaperLanguage.messages(BlockcraftApi.get().messages(), viewer);
            closeButton(ToolbarButton.LEFT);
            if (others) {
                var own = entries.getFirst();
                toolbar(ToolbarButton.MIDDLE, labelled(Items.head(own.player().getUniqueId(), own.player().getName())
                        .name(shared.get("stats-menu.players")).lore(shared.get("stats-menu.players-lore"))),
                        player -> new PlayersMenu(player, entries).open(player));
            }
            toolbar(ToolbarButton.RIGHT, labelled(Items.head(globalHead).name(messages.get("menu.stats.global"))),
                    player -> new GlobalMenu(player).open(player));
            for (int index = 0; index < lines.size(); index++) {
                area(lineSlot(index), HALF_COLUMNS, 1);
                set(lineSlot(index), MenuIcon.PAGE.item().name(lines.get(index)).build());
            }
        }

        /** A button the pack writes out instead of drawing its item; a client without the pack sees the item. */
        private static ItemStack labelled(Items.Builder item) {
            return MenuIcon.picture(item, MenuIcon.EMPTY_MODEL.value()).build();
        }

        private Component buttonLabel(int column, String key, TextColor ink) {
            var label = UiFont.capitals(PlainTextComponentSerializer.plainText().serialize(shared.get(key)),
                    UiFont.LABEL_LETTERS);
            return UiFont.rowLabel(column, (BUTTON_WIDTH - label.length() * UiFont.LABEL_ADVANCE) / 2, label, ink);
        }

        @Override
        protected Optional<Component> screen() {
            var screen = UiFont.menuTitle(1 + (lines.size() + 1) / 2, true, true, Component.empty());
            screen = screen.append(others ? buttonLabel(3, "stats-menu.players", BUTTON_INK) : UiFont.noToolbarButton(3))
                    .append(buttonLabel(6, "stats-menu.top", NamedTextColor.WHITE));
            for (int index = 0; index < lines.size(); index++) {
                var parts = nameAndValue(PlainTextComponentSerializer.plainText().serialize(lines.get(index)));
                int slot = lineSlot(index);
                screen = screen.append(UiFont.rowLabel(slot, LABEL_INSET, parts.getFirst(), NAME))
                        .append(UiFont.rowLabel(slot, HALF_WIDTH - LABEL_INSET - parts.getLast().length() * UiFont.LABEL_ADVANCE,
                                parts.getLast(), NamedTextColor.WHITE));
            }
            return Optional.of(screen.append(UiFont.plaqueTitle(title)));
        }

        @Override
        protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        }
    }

    private final class PlayersMenu extends ListMenu<Entry> {

        private final Messages localized;

        PlayersMenu(Player viewer, List<Entry> entries) {
            super(rowsFor(entries.size()), PaperLanguage.messages(BlockcraftApi.get().messages(), viewer).get("stats-menu.players-title"));
            localized = PaperLanguage.messages(messages, viewer);
            backButton(StatsMenus.this::open);
            show(entries);
        }

        @Override
        protected ItemStack icon(Entry entry) {
            return Items.head(entry.player().getUniqueId(), entry.player().getName())
                    .name(localized.get("menu.stats.player", entry.numbers()))
                    .lore(localized.getLines(playerLore, entry.numbers()))
                    .build();
        }

        @Override
        protected boolean selectable(Entry entry) {
            return false;
        }

        @Override
        protected void onSelect(Player player, Entry entry, InventoryClickEvent event) {
        }
    }

    private final class GlobalMenu extends Menu {

        GlobalMenu(Player viewer) {
            super(ROWS, PaperLanguage.messages(messages, viewer).get("menu.global-stats.title"));
            var localized = PaperLanguage.messages(messages, viewer);
            CATEGORIES.forEach((slot, stat) -> set(slot, Items.of(Material.PAPER)
                    .name(localized.get("menu.global-stats." + stat.name().toLowerCase(Locale.ROOT)))
                    .build()));
            backButton(StatsMenus.this::open);
        }

        @Override
        protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
            close(player);
            var stat = CATEGORIES.get(slot);
            if (stat != null) {
                topList.send(player, stat);
            }
        }
    }
}
