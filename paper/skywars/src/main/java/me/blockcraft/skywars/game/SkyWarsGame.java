package me.blockcraft.skywars.game;

import me.blockcraft.api.game.BlockChanges;
import me.blockcraft.api.game.Ring;
import me.blockcraft.api.game.VoidLine;
import me.blockcraft.api.kit.KitSelection;
import me.blockcraft.api.kit.KitShop;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.skywars.config.SkyWarsConfig;
import me.blockcraft.skywars.kit.Kit;
import me.blockcraft.skywars.map.ArenaBuilder;
import me.blockcraft.skywars.map.MapVote;
import me.blockcraft.skywars.map.SkyArena;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.OptionalInt;

/**
 * One round of SkyWars, as GommeHD played it: every player on their own island over the void with a
 * kit and three chests, the better loot on the semi-middles and the best in the middle. The chests fill once more
 * after a while, later the border closes on the middle, and the last player alive wins.
 */
public final class SkyWarsGame implements RoundHost.Game {

    private static final long TICKS_PER_SECOND = 20L;
    private static final Set<Integer> REFILL_WARNINGS = Set.of(60, 10);

    private final Plugin plugin;
    private final SkyWarsConfig config;
    private final Messages messages;
    private final World world;
    private final Location lobbySpawn;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown countdown;
    private final LobbyHotbar hotbar;
    private final LobbyEntrance entrance;
    private final GameSidebar sidebar;
    private final MapVote vote;
    private final KitSelection<Kit> kits;
    private Optional<SkyArena> arena = Optional.empty();
    private Optional<Chests> chests = Optional.empty();
    private boolean frozen;
    private int elapsed;

    public SkyWarsGame(Plugin plugin, GameConfig gameConfig, SkyWarsConfig config, Messages messages, World world,
                       Location lobbySpawn, StatsRepository stats, StatsMenus statsMenus) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.world = world;
        this.lobbySpawn = lobbySpawn;
        this.summary = new RoundSummary(plugin, messages, new RoundSummary.Rewards(config.rewards().kill(), config.rewards().win()), stats);
        this.round = new Round(plugin, new Arena(messages, Sounds.JOIN), summary, config.maxPlayers(), gameConfig);
        this.countdown = new LobbyCountdown(plugin, round, gameConfig, this::start);
        this.vote = new MapVote(messages);
        this.kits = new KitSelection<>(plugin, round, PlayerSetting.SKYWARS_KIT, Kit.STANDARD, config.kits()::free, this::show);
        var kitShop = new KitShop<>(messages, kits, config.kits(), (localized, kit) -> localized.getLines("kit." + kit.key() + ".contents"));
        this.hotbar = new LobbyHotbar(plugin, List.of(
                new LobbyHotbar.Choice(MenuIcon.SKYWARS, player -> PaperLanguage.messages(messages, player).get("item.kits"), kitShop::open),
                new LobbyHotbar.Choice(MenuIcon.VOTE, player -> PaperLanguage.messages(messages, player).get("item.vote"), this::isLobby, this::openVote)),
                statsMenus, countdown);
        this.sidebar = new GameSidebar(messages.get("scoreboard.title"), round);
        this.entrance = new LobbyEntrance(round, countdown, hotbar, () -> Optional.of(lobbySpawn),
                () -> Optional.of(arena.map(SkyArena::spectatorSpawn).filter(spawn -> isIngame()).orElse(lobbySpawn)),
                OptionalInt.of(config.countdowns().full()), kits::restore);
    }

    public GamePhase phase() {
        return round.phase();
    }

    public boolean isLobby() {
        return phase() == GamePhase.LOBBY;
    }

    public boolean isIngame() {
        return phase() == GamePhase.INGAME;
    }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return countdown;
    }

    public LobbyHotbar hotbar() {
        return hotbar;
    }

    public MapVote vote() {
        return vote;
    }

    public SkyWarsConfig config() {
        return config;
    }

    /** Nobody is hurt, throws, places or uses anything while the players wait in their cages. */
    public boolean frozen() {
        return frozen;
    }

    public boolean isPlaying(Player player) {
        return round.isPlaying(player);
    }

    public boolean inArena(World other) {
        return world.equals(other);
    }

    private static Component kitName(Messages messages, Kit kit) {
        return messages.get("kit." + kit.key() + ".name");
    }

    @Override
    public void join(Player player) {
        entrance.admit(player);
        refreshAll();
    }


    @Override
    public void quit(Player player) {
        round.dieOnQuit(player);
        leave(player);
    }

    private void leave(Player player) {
        boolean wasPlaying = round.leave(player);
        kits.forget(player);
        vote.withdraw(player);
        refreshAll();
        if (wasPlaying) {
            checkWinner(true);
        }
    }

    @Override
    public void vanished(Player player) {
        if (isIngame() && round.isPlaying(player)) {
            leave(player);
            round.watch(player);
        } else if (isLobby()) {
            vote.withdraw(player);
        }
    }

    private void openVote(Player player) {
        if (isLobby()) {
            vote.open(player);
        }
    }

    /** /forcemap: staff choose the map while the lobby waits. */
    public Optional<Component> forceMap(String key, Messages localized) {
        return vote.force(key, localized);
    }

    private void start() {
        var theme = vote.decide();
        var built = ArenaBuilder.build(world, theme);
        arena = Optional.of(built);
        var border = world.getWorldBorder();
        border.setCenter(0.5, 0.5);
        border.setSize(built.borderRadius() * 2.0);
        var filled = new Chests(config.loot(), built.chests());
        filled.fill();
        chests = Optional.of(filled);
        int radius = built.borderRadius();
        round.playArea(world, new BoundingBox(-radius, world.getMinHeight(), -radius, radius + 1, world.getMaxHeight(), radius + 1));
        round.map(PlainTextComponentSerializer.plainText().serialize(vote.name(theme)));
        round.enter(GamePhase.INGAME);
        var players = new ArrayList<>(round.players());
        Collections.shuffle(players);
        var slots = Ring.spread(players.size(), built.spawns().size());
        for (int index = 0; index < players.size(); index++) {
            var player = players.get(index);
            PlayerReset.reset(player, GameMode.SURVIVAL);
            config.combat().apply(player);
            player.teleport(built.spawns().get(slots.get(index)));
            kits.kit(player).equip(player);
            var localized = PaperLanguage.messages(messages, player);
            player.sendMessage(localized.get("round.kit", Placeholder.component("kit", kitName(localized, kits.kit(player)))));
        }
        round.spectators().forEach(spectator -> spectator.teleport(built.spectatorSpawn()));
        frozen = true;
        elapsed = 0;
        refreshAll();
        round.timer(RoundStart.freeze(plugin, config.countdowns().freeze(), round::players, viewer -> PaperLanguage.messages(messages, viewer).get("round.subtitle"), () -> {
            frozen = false;
            openCages(built);
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.start"));
            startClock();
        }));
    }

    /** Nobody could touch a cage while the players stood frozen, so all of it goes. */
    private static void openCages(SkyArena built) {
        BlockChanges.set(built.cages(), Material.AIR);
    }

    private void startClock() {
        int seconds = config.countdowns().round();
        round.clock(new TimerBar(messages, "timer.round", seconds), remaining -> {
            elapsed = seconds - remaining;
            int untilRefill = config.countdowns().refillAfter() - elapsed;
            if (REFILL_WARNINGS.contains(untilRefill)) {
                PaperLanguage.broadcast(language -> messages.forLanguage(language).get("refill.soon", Formatter.number("seconds", untilRefill)));
            }
            if (untilRefill == 0) {
                refill();
            }
            if (elapsed == config.countdowns().borderAfter()) {
                shrinkBorder(remaining);
            }
            round.announceEnd(remaining);
            refreshAll();
        }, () -> {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.draw"));
            endRound();
        });
    }

    private void refill() {
        chests.ifPresent(Chests::fill);
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("refill.done"));
        Sounds.NOTIFY.playToAll();
    }

    private void shrinkBorder(int remaining) {
        world.getWorldBorder().changeSize(config.arena().finalRadius() * 2.0, remaining * TICKS_PER_SECOND);
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("border.shrinking", Formatter.number("radius", config.arena().finalRadius())));
        round.players().forEach(Sounds.NOTIFY::play);
    }

    public void death(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        event.deathMessage(null);
        if (!isIngame() || !round.isPlaying(victim)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
        var death = summary.resolveDeath(event);
        death.broadcast();
        death.killer().ifPresent(killer -> summary.awardKill(killer, victim, Defeat.OUT));
        summary.death(victim);
        round.eliminate(victim);
        boolean quit = round.quitting(victim);
        Tasks.later(plugin, 1L, () -> checkWinner(quit));
        round.respawn(victim, 1L);
        refreshAll();
    }

    public void respawn(PlayerRespawnEvent event) {
        event.setRespawnLocation(isLobby() ? lobbySpawn : arena.map(SkyArena::spectatorSpawn).orElse(lobbySpawn));
    }

    /** After the round everyone stays above the islands: whoever falls while the recap shows is put back at the spectators' spawn. */
    public VoidLine voidLine() {
        return new VoidLine(round, config.arena()::voidHeight, () -> arena.map(SkyArena::spectatorSpawn));
    }

    /**
     * A death asks a tick later, so that everyone dying in the same tick is out first, and before the respawn, so that
     * the dead respawn into the ended round; when nobody is left, the round is a draw.
     */
    private void checkWinner(boolean opponentLeft) {
        if (!isIngame() || round.playerCount() > 1) {
            return;
        }
        var winners = round.players();
        winners.forEach(summary::awardWin);
        winners.stream().findFirst().ifPresentOrElse(
                winner -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get(opponentLeft ? "round.winner-left" : "round.winner",
                        Placeholder.component("player", winner.displayName()))),
                () -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.no-survivor")));
        endRound();
    }

    private void endRound() {
        frozen = false;
        round.end();
        refreshAll();
    }

    @Override
    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    private void show(Player player) {
        var localized = PaperLanguage.messages(messages, player);
        var icons = GameSidebar.icons(player);
        var kit = new GameSidebar.Section(localized.get("scoreboard.kit", icons), GameSidebar.value(kitName(localized, kits.kit(player))));
        switch (phase()) {
            case LOBBY -> sidebar.lobby(player, config.maxPlayers(), localized.get("scoreboard.map-vote"), List.of(kit));
            case INGAME -> {
                var map = arena.map(built -> MapVote.name(localized, built.theme())).orElseGet(Component::empty);
                int untilRefill = config.countdowns().refillAfter() - elapsed;
                var refill = new GameSidebar.Section(localized.get("scoreboard.refill", icons), GameSidebar.value(untilRefill > 0
                        ? Component.text(TimerBar.clock(untilRefill)) : localized.get("scoreboard.refilled")));
                var sections = round.isPlaying(player)
                        ? List.of(new GameSidebar.Section(localized.get("scoreboard.kills", icons),
                        GameSidebar.value(Component.text(summary.kills(player)))), refill)
                        : List.of(refill);
                sidebar.round(player, config.maxPlayers(), config.countdowns().round() - elapsed, map, sections);
            }
            case ENDING -> sidebar.end(player, summary.winnerNames().stream().<Component>map(Component::text).toList());
        }
    }

    @Override
    public void close() {
        countdown.cancel();
        round.stop();
    }
}
