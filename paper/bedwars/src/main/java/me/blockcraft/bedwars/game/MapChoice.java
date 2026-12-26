package me.blockcraft.bedwars.game;

import me.blockcraft.api.game.Ballot;
import me.blockcraft.api.game.VoteMenu;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.bedwars.config.BedWarsConfig;
import me.blockcraft.bedwars.map.ArenaMap;
import me.blockcraft.bedwars.map.Era;
import me.blockcraft.bedwars.map.MapPool;
import me.blockcraft.common.calendar.NetworkCalendar;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Which map the round is played on. The lobby votes among a few maps drawn from the pool, or leaves it to chance,
 * until shortly before the start, when the vote decides, unless someone forced a map before. The draw takes the
 * old server's maps while OG mode is on and the current ones otherwise, and is drawn again when staff switch it
 * before the vote is decided. The chosen map is copied into place in the background at once, unless a fresh copy is
 * there already, so that the start only has to load it.
 */
final class MapChoice {

    private final BedWarsConfig config;
    private final Messages messages;
    private final MapPool pool;
    private final ArenaCopies arenas;
    private final NetworkCalendar calendar;
    private final Random random = new Random();
    private Era drawnFor;
    private Ballot<String> ballot;
    private List<ArenaMap> choices;
    private Optional<ArenaMap> chosen = Optional.empty();
    private boolean forced;

    MapChoice(BedWarsConfig config, Messages messages, MapPool pool, ArenaCopies arenas, NetworkCalendar calendar) {
        this.config = config;
        this.messages = messages;
        this.pool = pool;
        this.arenas = arenas;
        this.calendar = calendar;
        redraw();
    }

    boolean hasMaps() {
        return choices.stream().anyMatch(arenas::free);
    }

    Optional<ArenaMap> chosen() {
        return chosen;
    }

    List<String> playable() {
        return available().stream().map(ArenaMap::key).toList();
    }

    Optional<ArenaMap> playable(String key) {
        return available().stream().filter(map -> map.key().equals(key)).findFirst();
    }

    void openMenu(Player player) {
        if (chosen.isPresent()) {
            VoteMenu.closed(player, messages);
            return;
        }
        followEra();
        var localized = PaperLanguage.messages(messages, player);
        var options = choices.stream().filter(arenas::free)
                .map(map -> new VoteMenu.Option(Optional.of(map.key()),
                        localized.get("vote.map", Placeholder.unparsed("map", map.name())), new ItemStack(map.icon()),
                        builders(localized, map), ballot.votes(Optional.of(map.key())))).toList();
        var title = drawnFor == Era.OG ? "vote.title-og" : "vote.title";
        new VoteMenu(player, localized.get(title), options, Optional.of(ballot.votes(Optional.empty())),
                ballot.choiceOf(player.getUniqueId()), Optional.empty(), this::vote).open(player);
    }

    void withdraw(Player player) {
        ballot.withdraw(player.getUniqueId());
    }

    /** Closes the vote with its winner; false if the map was chosen already or the pool has none. */
    boolean decide() {
        if (chosen.isPresent()) {
            return false;
        }
        followEra();
        var candidates = choices.stream().filter(arenas::free)
                .map(ArenaMap::key).toList();
        if (candidates.isEmpty()) {
            redraw();
            candidates = choices.stream().map(ArenaMap::key).toList();
        }
        var winner = ballot.winner(candidates, random).flatMap(this::choice);
        winner.ifPresent(map -> choose(map, false));
        return winner.isPresent();
    }

    void force(ArenaMap map) {
        choose(map, true);
    }

    /** The lobby fell back below its minimum after the vote closed: unless a map was forced, it is held again. */
    boolean reopen() {
        if (chosen.isEmpty() || forced) {
            return false;
        }
        redraw();
        return true;
    }

    /** The chosen map's world, once its copy is done, which normally happened while the lobby counted down. */
    World load() {
        return arenas.load(chosen.orElseThrow());
    }

    /** A fresh draw of maps for a new vote; a menu still showing the old draw closes. */
    void redraw() {
        Bukkit.getOnlinePlayers().stream()
                .filter(player -> player.getOpenInventory().getTopInventory().getHolder(false) instanceof VoteMenu)
                .forEach(Menu::close);
        chosen = Optional.empty();
        forced = false;
        drawnFor = Era.of(calendar);
        var drawn = new ArrayList<>(drawnFor.pick(available()));
        Collections.shuffle(drawn, random);
        choices = List.copyOf(drawn.subList(0, Math.min(config.voteMaps(), drawn.size())));
        ballot = new Ballot<>();
    }

    private void followEra() {
        if (Era.of(calendar) != drawnFor) {
            redraw();
        }
    }

    /** {@code key} empty is a vote to leave the map to chance. */
    private void vote(Player player, Optional<String> key) {
        Menu.close(player);
        if (chosen.isPresent() || (key.isPresent() && choice(key.get()).isEmpty())) {
            VoteMenu.closed(player, messages);
            return;
        }
        var option = key.flatMap(this::choice).<Component>map(map -> Component.text(map.name()))
                .orElseGet(() -> PaperLanguage.messages(messages, player).get("vote.chance"));
        boolean changed = ballot.cast(player.getUniqueId(), key).isPresent();
        VoteMenu.confirm(player, messages, option, changed);
    }

    private Optional<ArenaMap> choice(String key) {
        return choices.stream().filter(map -> map.key().equals(key) && arenas.free(map)).findFirst();
    }

    private List<ArenaMap> available() {
        return pool.playable(config.teams()).stream().filter(arenas::free).toList();
    }

    private static List<Component> builders(Messages messages, ArenaMap map) {
        return map.builders().isEmpty()
                ? List.of()
                : List.of(messages.get("vote.builders", Placeholder.unparsed("builders", String.join(", ", map.builders()))));
    }

    private void choose(ArenaMap map, boolean forcedChoice) {
        if (!arenas.free(map)) {
            throw new IllegalStateException("The map is already loaded: " + map.key());
        }
        chosen = Optional.of(map);
        forced = forcedChoice;
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("vote.result", Placeholder.unparsed("map", map.name())));
        Sounds.NOTIFY.playToAll();
        arenas.prepare(map);
    }
}
