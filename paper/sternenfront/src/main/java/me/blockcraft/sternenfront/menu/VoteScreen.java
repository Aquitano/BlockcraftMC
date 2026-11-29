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
 * the pack with its votes and its name under its picture, or beside it where a shelf holds four. The leading cards' votes are gold and the viewer's own card
 * is framed. The chest's title draws all of that and is fixed once the chest is open, so the game opens the screen
 * anew for everyone looking at it when a vote changes it.
 */
public final class VoteScreen extends Menu {

    private static final int ROWS = 6;
    private static final int COLUMNS = 9;
    private static final int BOTS_ROW = 1;
    private static final int MAPS_ROW = 4;
    /** A shelf of this many cards takes the wide tiles, whose two lines start this far into the tile, right of its picture. */
    private static final int WIDE_CARDS = 4;
    private static final int WIDE_TEXT = 28;
    private static final int HEADING = 0x9CA6B8;
    private static final int MUTED = 0x9CA6B8;
    private static final int WHITE = 0xFFFFFF;
    private static final int GOLD = 0xFFD447;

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
     * map once its vote closed; {@code settledNote} is the message that says so on the card, and {@code settledNote-lore} in its tooltip. Only an {@code open} shelf takes votes.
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
        lore.add(shared.get("vote.votes", Formatter.number("votes", card.votes())));
        if (shelf.stands(card)) {
            lore.add(messages.get(shelf.settledNote() + "-lore"));
        } else if (shelf.leading(card)) {
            lore.add(messages.get("vote.screen.leading-lore"));
        }
        if (mine) {
            lore.add(shared.get("vote.own"));
        }
        if (shelf.open()) {
            lore.add(shared.get("vote.choose"));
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
            boolean beside = row == BOTS_ROW;
            screen.append(UiFont.rowLabel((row - 1) * COLUMNS + (beside ? 3 : 0), beside ? 2 : 0, capitals(shelf.heading()),
                    TextColor.color(HEADING)));
            placed.forEach((tile, card) -> {
                if (shelfRow(tile.slot()) != row) {
                    return;
                }
                int tone = shelf.leading(card) ? GOLD : shelf.stands(card) ? WHITE : MUTED;
                if (tile.shape() == MenuTile.Shape.LARGE) {
                    screen.append(UiFont.tile(tile, Component.text(card.label())));
                    screen.append(UiFont.note(tile, capitals(note(shelf, card)), TextColor.color(tone)));
                } else {
                    int text = DeployScreen.x(tile.slot()) + WIDE_TEXT;
                    int top = DeployScreen.y(tile.slot());
                    int room = tile.shape().width() - WIDE_TEXT - 2;
                    screen.append(UiFont.tile(tile, Component.empty()));
                    screen.append(DeployScreen.labelAt(text, top + 1, card.label(), WHITE, room));
                    screen.append(DeployScreen.labelAt(text, top + 9, note(shelf, card), tone, room));
                }
                if (shelf.own().equals(Optional.of(card.key()))) {
                    screen.append(UiFont.selected(tile));
                }
            });
        });
        return Optional.of(screen.append(title).build());
    }

    private String note(Shelf shelf, Card card) {
        var votes = Formatter.number("votes", card.votes());
        return plain(shelf.stands(card) ? messages.get(shelf.settledNote()) : shelf.leading(card) ? messages.get("vote.screen.leading", votes)
                : messages.get(card.votes() == 1 ? "vote.screen.vote" : "vote.screen.votes", votes));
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
