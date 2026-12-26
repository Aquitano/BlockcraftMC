package me.blockcraft.api.menu;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class TeamRoster<T> {

    public enum Crest {
        RED, LIME, PURPLE, YELLOW, LIGHT_BLUE, ORANGE, CYAN, PINK, REPUBLIC, SEPARATISTS,
        WHITE, BLACK, MAGENTA, GRAY, LIGHT_GRAY, BLUE, BROWN, GREEN
    }

    public record Entry<T>(T team, Component name, Component shortName, Material icon, Crest crest,
                           List<UUID> members, int capacity) {
        public Entry {
            members = List.copyOf(members);
        }

        public Entry(T team, Component name, Material icon, Crest crest, List<UUID> members, int capacity) {
            this(team, name, name, icon, crest, members, capacity);
        }
    }

    private final Round round;
    private final Messages gameMessages;
    private final Function<Messages, List<Entry<T>>> entries;
    private final BiConsumer<Player, T> join;

    public TeamRoster(Round round, Messages gameMessages, Function<Messages, List<Entry<T>>> entries, BiConsumer<Player, T> join) {
        this.round = round;
        this.gameMessages = gameMessages;
        this.entries = entries;
        this.join = join;
    }

    public void open(Player player) {
        open(player, 0, false);
    }

    private void open(Player player, int page, boolean seatTaken) {
        BlockcraftApi.get().playerTasks().navigate(player, () -> eligible(player), viewer -> show(viewer, page, seatTaken));
    }

    private boolean eligible(Player player) {
        return round.phase() == GamePhase.LOBBY && round.isPlaying(player);
    }

    private void show(Player player, int page, boolean seatTaken) {
        var messages = PaperLanguage.messages(BlockcraftApi.get().messages(), player);
        var teams = entries.apply(PaperLanguage.messages(gameMessages, player));
        new Page<>(this, player, messages, teams, page, seatTaken).openNow(player);
    }

    public void seatTaken(Player player) {
        if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Page<?> shown && shown.roster == this) {
            open(player, shown.page, true);
        }
    }

    public void refresh() {
        for (var player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Page<?> shown && shown.roster == this) {
                BlockcraftApi.get().playerTasks().update(player, viewer -> {
                    if (eligible(viewer)) show(viewer, shown.page, false);
                    else viewer.closeInventory();
                });
            }
        }
    }

    private enum State {
        OWN("own", 0xffdc90), FULL("full", 0xd4cdd0), OPEN("open", 0xb5e7bb);

        final String key;
        final TextColor ink;

        State(String key, int ink) {
            this.key = key;
            this.ink = TextColor.color(ink);
        }
    }

    private static final class Page<T> extends Menu {
        private static final int PAGE_SIZE = 4;
        private static final Key FONT = Key.key("blockcraft", "team_roster");
        private static final Key TITLE_FONT = Key.key("blockcraft", "navigator/title");
        private static final TextColor CREAM = TextColor.color(0xffedca);
        private static final TextColor PAPER_INK = TextColor.color(0x332d2c);
        private final TeamRoster<T> roster;
        private final Messages messages;
        private final List<Entry<T>> visible;
        private final int page;
        private final TextComponent.Builder art = Component.text();

        Page(TeamRoster<T> roster, Player viewer, Messages messages, List<Entry<T>> teams, int requestedPage, boolean seatTaken) {
            super(rows(teams.size()), messages.get("team-roster.title"));
            this.roster = roster;
            this.messages = messages;
            int pages = Math.max(1, Math.ceilDiv(teams.size(), PAGE_SIZE));
            page = Math.clamp(requestedPage, 0, pages - 1);
            visible = teams.subList(page * PAGE_SIZE, Math.min(teams.size(), (page + 1) * PAGE_SIZE));
            int rows = rows(teams.size());
            int frame = rows == 3 ? 0 : rows == 5 ? 1 : 2;
            sprite(0, 0xe000, 176);
            for (int i = 0; i < rows - 1; i++) sprite(0, 0xe010 + i, 176);
            sprite(0, 0xe020 + frame, 176);
            String title = UiFont.capitals(UiFont.titleLabel(messages.get("team-roster.title")), UiFont.LABEL_LETTERS);
            int width = UiFont.width(Component.text(title)) + title.length();
            at((176 - width) / 2, Component.text(title, CREAM).font(TITLE_FONT), width);
            center(52, 0, messages.get("team-roster.team"), CREAM);
            center(111, 0, messages.get("team-roster.seats"), CREAM);
            center(146, 0, messages.get("team-roster.status"), CREAM);
            for (int i = 0; i < visible.size(); i++) row(i, viewer, visible.get(i));
            if (teams.isEmpty()) {
                center(88, 1, messages.get("team-roster.empty"), CREAM);
                area(13, 1, 1);
                info(13, Items.of(Material.PAPER).name(messages.get("team-roster.empty")).build());
            }
            if (pages > 1) {
                arrow(45, false, page > 0);
                arrow(53, true, page < pages - 1);
                var marker = messages.get("team-roster.page", Placeholder.unparsed("page", (page + 1) + "/" + pages));
                center(88, 5, marker, CREAM);
                area(49, 1, 1);
                info(49, Items.of(Material.PAPER).name(marker).build());
            }
            label(8, 6 + frame, messages.get(seatTaken ? "team-roster.seat-taken" : "team-roster.inventory"),
                    TextColor.color(seatTaken ? 0xffd293 : 0xe7dfe6));
        }

        private static int rows(int count) {
            return count <= 2 ? 3 : count <= PAGE_SIZE ? 5 : 6;
        }

        private void row(int i, Player viewer, Entry<T> team) {
            int slot = (i + 1) * 9;
            var state = team.members().contains(viewer.getUniqueId()) ? State.OWN
                    : team.members().size() >= team.capacity() ? State.FULL : State.OPEN;
            var status = messages.get("team-roster." + state.key);
            String count = team.members().size() + "/" + team.capacity();
            sprite(7, 0xe030 + i, 162);
            sprite(10, 0xe040 + i * 32 + team.crest().ordinal(), 19);
            var seats = Component.text(UiFont.fit(count, 30));
            int seatsX = 111 - UiFont.width(seats) / 2;
            label(36, i + 1, Component.text(UiFont.fit(plain(team.shortName()), seatsX - 36 - 2)), PAPER_INK);
            label(seatsX, i + 1, seats, PAPER_INK);
            var badge = Component.text(UiFont.fit(plain(status), 32));
            int x = 146 - (9 + UiFont.width(badge)) / 2;
            sprite(x, 0xe0d0 + i * 4 + state.ordinal(), 7);
            label(x + 9, i + 1, badge, state.ink);

            var lore = new ArrayList<Component>();
            lore.add(messages.get("team-roster.count", Placeholder.unparsed("count", count)));
            for (var id : team.members()) {
                String name = Bukkit.getOfflinePlayer(id).getName();
                var member = name == null ? messages.get("team-roster.unknown") : Component.text(name, NamedTextColor.WHITE);
                lore.add(id.equals(viewer.getUniqueId()) ? messages.get("team-roster.you", Placeholder.component("player", member)) : member);
            }
            if (team.members().isEmpty()) lore.add(messages.get("team-roster.no-players"));
            lore.add(Component.empty());
            lore.add(messages.get("team-roster.hint-" + state.key).color(state.ink));
            var item = Items.of(team.icon()).name(messages.get("team-roster.row", Placeholder.component("team", team.name()),
                    Placeholder.unparsed("count", count), Placeholder.component("status", status.color(state.ink)))).lore(lore).hideAttributes();
            area(slot, 9, 1);
            if (state == State.OPEN) set(slot, item.build());
            else info(slot, (state == State.OWN ? item.glow() : item).build());
        }

        private void arrow(int slot, boolean next, boolean enabled) {
            sprite(next ? 151 : 7, 0xe0c0 + (next ? 2 : 0) + (enabled ? 1 : 0), 18);
            var icon = Items.of(enabled ? Material.ARROW : Material.GRAY_DYE).name(messages.get(next ? "menu.next" : "menu.previous")).build();
            area(slot, 1, 1);
            if (enabled) set(slot, icon);
            else info(slot, icon);
        }

        private void sprite(int x, int glyph, int width) {
            at(x, Component.text((char) glyph, NamedTextColor.WHITE).font(FONT), width + 1);
        }

        private void center(int x, int line, Component text, TextColor ink) {
            label(x - UiFont.width(text) / 2, line, text, ink);
        }

        private void label(int x, int line, Component text, TextColor ink) {
            var glyphs = new StringBuilder();
            plain(text).codePoints().forEach(letter -> {
                if (letter == ' ') glyphs.append(' ');
                else {
                    int accent = UiFont.TEXT_ACCENTS.indexOf(letter);
                    int index = accent >= 0 ? 94 + accent : (letter >= 33 && letter <= 126 ? letter : '?') - 33;
                    glyphs.append((char) (0xe100 + line * 128 + index));
                }
            });
            at(x, Component.text(glyphs.toString(), ink).font(FONT), UiFont.width(text));
        }

        private static String plain(Component text) {
            return PlainTextComponentSerializer.plainText().serialize(text);
        }

        private void at(int x, Component part, int advance) {
            art.append(UiFont.space(x - 8)).append(part).append(UiFont.space(8 - x - advance));
        }

        @Override protected boolean fillEmptySlots() { return false; }
        @Override protected Optional<Component> screen() { return Optional.of(art.build()); }

        @Override
        protected void onClick(Player player, int slot, ItemStack clicked, InventoryClickEvent event) {
            if (!roster.eligible(player)) close(player);
            else if (slot == 45 || slot == 53) roster.open(player, page + (slot == 45 ? -1 : 1), false);
            else roster.join.accept(player, visible.get(slot / 9 - 1).team());
        }

        @Override
        protected void onSettingChanged(Player player, PlayerSetting setting) {
            if (setting == PlayerSetting.LANGUAGE) roster.open(player, page, false);
        }
    }
}
