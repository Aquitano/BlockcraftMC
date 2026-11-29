package me.blockcraft.sternenfront.menu;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuTile;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * The lobby's one vote: the bots' strength on the upper shelf and the maps on the lower, each option a large card of
 * the pack with its votes and its name under its picture, or beside it where a shelf holds four. Every card counts its
 * votes; the leading ones count in gold beside a star, and the viewer's own card is framed. Each shelf's heading says
 * that it takes one vote, and under it which option the viewer voted for, or what stands without a vote. Beside the
 * title stands whom the vote binds, and the foot of the chest explains the star and how a tie ends, so no rule waits in
 * a tooltip. The chest's title draws all of that and is fixed once the chest is open, so the game opens the screen
 * anew for everyone looking at it when a vote changes it.
 */
public final class VoteScreen extends Menu {

    private static final int ROWS = 6;
    private static final int COLUMNS = 9;
    private static final int BOTS_ROW = 1;
    private static final int MAPS_ROW = 4;
    /** A shelf of this many cards takes the wide tiles, whose two lines start this far into the tile, right of its picture. */
    private static final int WIDE_CARDS = 4;
    private static final int WIDE_TEXT = 27;
    /** Where a large tile's count is written, from its left and its top; the leader's star follows it on that line. */
    private static final int LARGE_TEXT = 3;
    private static final int LARGE_NOTE = 19;
    private static final int STAR_GAP = 2;
    /** A heading's two lines, from the top of its row, and the foot of the chest under the lower shelf. */
    private static final int HEADING_TOP = 2;
    private static final int LINE = 8;
    private static final int FOOT_TOP = 129;
    /** The rule beside the chest's title, in the label's capitals on the title's line. */
    private static final int RULE_TOP = 7;
    private static final int RULE_GAP = 5;
    private static final int RIGHT = 168;
    private static final int CHEST_WIDTH = 176;
    private static final int MUTED = DeployScreen.MUTED;
    private static final int WHITE = DeployScreen.WHITE;
    private static final int GOLD = DeployScreen.GOLD;

    /** What the pack draws for a map and what a client without it sees. */
    public record MapArt(MenuTile card, Material icon) {

        public static final MapArt UNKNOWN = new MapArt(MenuTile.STERNENFRONT_MAP_UNKNOWN, Material.MAP);

        /** {@code vote.maps} of the config: a map's key to its {@code card} and {@code icon}. */
        public static Map<String, MapArt> from(ConfigurationSection maps) {
            var art = new HashMap<String, MapArt>();
            for (String key : maps.getKeys(false)) {
                var map = maps.getConfigurationSection(key);
                art.put(key, new MapArt(MenuTile.valueOf("STERNENFRONT_MAP_" + map.getString("card", "unknown").toUpperCase(Locale.ROOT)),
                        Material.valueOf(map.getString("icon", UNKNOWN.icon().name()))));
            }
            return Map.copyOf(art);
        }
    }

    /** One option; {@code key} empty leaves the choice to chance, and {@code label} is the short name on the card. */
    public record Card(Optional<String> key, MenuTile art, Material icon, Component name, String label, List<Component> details,
                       long votes) { }

    /**
     * A row of up to three cards under {@code heading}. {@code own} is the viewer's vote, if they cast one. A
     * {@code settled} card stands whatever the votes say, as the configured strength does before the first vote and the
     * map once its vote closed; {@code settledNote-line} is the message that says so under the heading. Only an
     * {@code open} shelf takes votes.
     */
    public record Shelf(String heading, List<Card> cards, Optional<Optional<String>> own, Optional<Optional<String>> settled,
                        String settledNote, boolean open, BiConsumer<Player, Optional<String>> choose) {

        private boolean leading(Card card) {
            long most = cards.stream().mapToLong(Card::votes).max().orElse(0);
            return settled.isEmpty() && most > 0 && card.votes() == most;
        }

        private boolean stands(Card card) {
            return settled.filter(card.key()::equals).isPresent();
        }
    }

    private final Messages messages;
    private final Component title;
    private final Map<Integer, Shelf> shelves = new HashMap<>();
    private final Map<Integer, Card> cards = new HashMap<>();
    private final Map<MenuTile.Placement, Card> placed = new HashMap<>();

    /** {@code bots} is empty where no bots fight. */
    public VoteScreen(Messages messages, Optional<Shelf> bots, Shelf maps) {
        super(ROWS, messages.get("vote.title"));
        this.messages = messages;
        this.title = messages.get("vote.title");
        closeButton(ToolbarButton.LEFT);
        bots.ifPresent(shelf -> lay(BOTS_ROW, shelf));
        lay(MAPS_ROW, maps);
    }

    /**
     * Up to three cards as the pack's large tiles, centred; four as wide tiles, two to a row; more than that as plain
     * items over the shelf's two rows.
     */
    private void lay(int row, Shelf shelf) {
        shelves.put(row, shelf);
        int count = shelf.cards().size();
        var large = MenuTile.Shape.LARGE;
        var wide = MenuTile.Shape.WIDE;
        int fitting = COLUMNS / large.columns();
        for (int index = 0; index < count; index++) {
            var card = shelf.cards().get(index);
            if (count <= fitting) {
                place(shelf, card, row * COLUMNS + (fitting - count) * large.columns() / 2 + index * large.columns(), large);
            } else if (count <= WIDE_CARDS) {
                place(shelf, card, (row + index / 2) * COLUMNS + index % 2 * (COLUMNS - wide.columns()), wide);
            } else if (row * COLUMNS + index < ROWS * COLUMNS) {
                cards.put(row * COLUMNS + index, card);
                set(row * COLUMNS + index, item(shelf, card));
            }
        }
    }

    private void place(Shelf shelf, Card card, int slot, MenuTile.Shape shape) {
        cards.put(slot, card);
        placed.put(new MenuTile.Placement(slot, card.art(), shape), card);
        tile(slot, card.art(), shape, item(shelf, card));
    }

    private ItemStack item(Shelf shelf, Card card) {
        var shared = BlockcraftApi.get().messages();
        boolean mine = shelf.own().equals(Optional.of(card.key()));
        var lore = new ArrayList<>(card.details());
        if (mine) {
            lore.add(shared.get("vote.own"));
        }
        if (shelf.open()) {
            lore.add(messages.get("vote.choose"));
        }
        var item = Items.of(card.icon()).name(card.name()).lore(lore).hideAttributes();
        if (mine) {
            item.glow();
        }
        return item.build();
    }

    @Override
    protected Optional<Component> screen() {
        var screen = Component.text()
                .append(UiFont.menuTitle(ROWS, true, true, Component.empty()))
                .append(UiFont.overlaid(UiFont.Overlay.STERNENFRONT_VOTE, Component.empty()));
        shelves.forEach((row, shelf) -> {
            int left = row == BOTS_ROW ? DeployScreen.x(3) + 2 : DeployScreen.x(0);
            int top = DeployScreen.y((row - 1) * COLUMNS) + HEADING_TOP;
            boolean voted = shelf.own().isPresent();
            screen.append(DeployScreen.labelAt(left, top, shelf.heading(), MUTED, RIGHT - left));
            screen.append(DeployScreen.labelAt(left, top + LINE, standing(shelf), voted ? WHITE : MUTED, RIGHT - left));
            placed.forEach((tile, card) -> {
                if (shelfRow(tile.slot()) != row) {
                    return;
                }
                boolean leading = shelf.leading(card);
                int tone = leading ? GOLD : shelf.stands(card) ? WHITE : MUTED;
                String count = shelf.open() || card.votes() > 0 ? count(card) : "";
                int x = DeployScreen.x(tile.slot());
                int y = DeployScreen.y(tile.slot());
                if (tile.shape() == MenuTile.Shape.LARGE) {
                    screen.append(UiFont.tile(tile, Component.text(card.label())));
                    screen.append(UiFont.note(tile, capitals(count), TextColor.color(tone)));
                    int star = x + LARGE_TEXT + DeployScreen.labelWidth(count) + STAR_GAP;
                    if (leading && star + DeployScreen.ICON_ADVANCE <= x + tile.shape().width() - LARGE_TEXT) {
                        screen.append(DeployScreen.iconAt(star, y + LARGE_NOTE - 2, DeployScreen.Icon.RECOMMENDED, GOLD));
                    }
                } else {
                    int text = x + WIDE_TEXT;
                    int room = tile.shape().width() - WIDE_TEXT + 1;
                    int star = text + DeployScreen.labelWidth(count) + 1;
                    screen.append(UiFont.tile(tile, Component.empty()));
                    screen.append(DeployScreen.labelAt(text, y + 1, card.label(), WHITE, room));
                    screen.append(DeployScreen.labelAt(text, y + 1 + LINE, count, tone, room));
                    if (leading && star + DeployScreen.ICON_ADVANCE <= x + tile.shape().width()) {
                        screen.append(DeployScreen.iconAt(star, y - 1 + LINE, DeployScreen.Icon.RECOMMENDED, GOLD));
                    }
                }
                if (shelf.own().equals(Optional.of(card.key()))) {
                    screen.append(UiFont.selected(tile));
                }
            });
        });
        String rule = plain(messages.get("vote.screen.rule"));
        int ruleLeft = DeployScreen.x(0) + UiFont.width(title) + RULE_GAP;
        screen.append(DeployScreen.labelAt(ruleLeft, RULE_TOP, rule, WHITE, RIGHT - ruleLeft));
        String legend = plain(messages.get("vote.screen.legend"));
        int legendLeft = (CHEST_WIDTH - DeployScreen.ICON_ADVANCE - STAR_GAP - DeployScreen.labelWidth(legend)) / 2;
        screen.append(DeployScreen.iconAt(legendLeft, FOOT_TOP - 2, DeployScreen.Icon.RECOMMENDED, GOLD));
        screen.append(DeployScreen.labelAt(legendLeft + DeployScreen.ICON_ADVANCE + STAR_GAP, FOOT_TOP, legend, WHITE, CHEST_WIDTH));
        return Optional.of(screen.append(title).build());
    }

    /** Under a shelf's heading: the option the viewer voted for, else the one that stands without votes, else that they have not voted. */
    private String standing(Shelf shelf) {
        var own = shelf.own().flatMap(key -> card(shelf, key));
        var standing = shelf.settled().flatMap(key -> card(shelf, key));
        return plain(own.map(card -> messages.get("vote.screen.own", Placeholder.unparsed("option", card.label())))
                .or(() -> standing.map(card -> messages.get(shelf.settledNote() + "-line", Placeholder.unparsed("option", card.label()))))
                .orElseGet(() -> messages.get("vote.screen.none")));
    }

    private static Optional<Card> card(Shelf shelf, Optional<String> key) {
        return shelf.cards().stream().filter(card -> card.key().equals(key)).findFirst();
    }

    private String count(Card card) {
        return plain(messages.get(card.votes() == 1 ? "vote.screen.vote" : "vote.screen.votes", Formatter.number("votes", card.votes())));
    }

    /** The shelf a slot belongs to: each spans two rows of the chest. */
    private static int shelfRow(int slot) {
        return slot / COLUMNS < MAPS_ROW ? BOTS_ROW : MAPS_ROW;
    }

    private static String capitals(String text) {
        return UiFont.capitals(text, UiFont.LABEL_LETTERS);
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    @Override
    protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
        var card = cards.get(slot);
        if (card != null) {
            shelves.get(shelfRow(slot)).choose().accept(player, card.key());
        }
    }
}
