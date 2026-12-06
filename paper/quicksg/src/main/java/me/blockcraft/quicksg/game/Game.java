package me.blockcraft.quicksg.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.world.WaitingLobby;
import me.blockcraft.api.kit.KitSelection;
import me.blockcraft.api.kit.KitShop;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.api.config.Locations;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundScope;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.world.MainWorldCopy;
import me.blockcraft.api.world.MapBundle;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.quicksg.config.LocationKey;
import me.blockcraft.quicksg.config.QuickSGConfig;
import me.blockcraft.quicksg.kit.Kit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.OptionalInt;

public final class Game implements RoundHost.Game {

    private static final Set<Integer> PROTECTION_ANNOUNCEMENTS = Set.of(15, 10, 5, 4, 3, 2, 1);
    private static final double INGAME_MAX_HEALTH = 14.0;
    private static final long RESPAWN_DELAY_TICKS = 1L;
    private static final int SECONDS_PER_MINUTE = 60;
    /** QuickSG's group in the achievement catalog, {@code achievements.quicksg} in BlockcraftAPI's config.yml. */
    private static final String ACHIEVEMENTS = "quicksg";

    private final RoundScope plugin;
    private final QuickSGConfig config;
    private final Messages messages;
    private final Locations<LocationKey> locations;
    private final MainWorldCopy copy;
    /** The arena's places: the main world's until the round loads its own copy of it as it starts. */
    private Function<LocationKey, Optional<Location>> arena;
    private final GameScoreboard scoreboard;
    private final GameItems items;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown lobbyCountdown;
    private final LobbyHotbar lobbyHotbar;
    private final LobbyEntrance entrance;

    private boolean protection;
    private boolean frozen;
    private final KitSelection<Kit> kits;
    private Countdown protectionTimer;
    private Countdown gameTimer;

    public Game(RoundScope plugin, GameConfig gameConfig, QuickSGConfig config, Messages messages,
                Locations<LocationKey> locations, MainWorldCopy copy, StatsRepository stats, StatsMenus statsMenus,
                MapBundle map, GameItems items) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.locations = locations;
        this.copy = copy;
        this.arena = locations::get;
        this.items = items;
        this.summary = new RoundSummary(plugin, messages,
                new RoundSummary.Rewards(config.rewards().kill(), config.rewards().win()), stats);
        this.round = new Round(plugin, new Arena(messages, Sounds.QUICKSG_JOIN), summary, config.maxPlayers(), gameConfig);
        this.scoreboard = new GameScoreboard(messages, round, map, config.maxPlayers());
        this.lobbyCountdown = new LobbyCountdown(plugin, round, gameConfig, this::start);
        this.kits = new KitSelection<>(plugin, round, PlayerSetting.QUICKSG_KIT, Kit.STARTER, config.kits()::free, this::refreshScoreboard);
        var kitShop = new KitShop<>(messages, kits, config.kits(), (localized, kit) -> localized.getLines("kit." + kit.key() + ".contents"));
        this.lobbyHotbar = new LobbyHotbar(plugin,
                List.of(new LobbyHotbar.Choice(MenuIcon.QUICKSG, player -> PaperLanguage.messages(messages, player).get("item.kits"), kitShop::open)),
                statsMenus, lobbyCountdown);
        this.entrance = new LobbyEntrance(round, lobbyCountdown, lobbyHotbar, this::lobbySpawn,
                () -> isLobby() ? lobbySpawn() : arena.apply(LocationKey.SPECTATOR), OptionalInt.empty(), kits::restore);
    }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return lobbyCountdown;
    }

    public LobbyHotbar lobbyHotbar() {
        return lobbyHotbar;
    }

    public boolean isLobby() {
        return round.phase() == GamePhase.LOBBY;
    }

    public boolean isIngame() {
        return round.phase() == GamePhase.INGAME;
    }

    public boolean isEnding() {
        return round.phase() == GamePhase.ENDING;
    }

    public boolean protection() {
        return protection;
    }

    public boolean frozen() {
        return frozen;
    }

    public boolean isAlive(Player player) {
        return round.isPlaying(player);
    }

    public boolean isSpectator(Player player) {
        return round.isSpectator(player);
    }

    public List<Player> alivePlayers() {
        return round.players();
    }

    public void applyLobbyWorldBorder() {
        if (BlockcraftApi.get().waitingLobby().isEmpty()) {
            applyWorldBorder(LocationKey.LOBBY_CENTER, config.worldBorder().lobbyRadius());
        }
    }

    public Optional<Location> lobbySpawn() {
        return BlockcraftApi.get().waitingLobby().map(WaitingLobby::spawn)
                .or(() -> locations.get(LocationKey.LOBBY));
    }

    @Override
    public void join(Player player) {
        entrance.admit(player);
        refreshAll();
    }

    @Override
    public void vanished(Player player) {
        if (isIngame() && isAlive(player)) {
            leave(player);
            round.watch(player);
        }
    }

    @Override
    public void quit(Player player) {
        round.dieOnQuit(player);
        leave(player);
    }

    private void leave(Player player) {
        boolean wasPlaying = round.leave(player);
        kits.forget(player);
        refreshAll();
        if (wasPlaying) {
            checkWinner(true);
        }
    }

    public void handleDeath(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        if (!isIngame() || !isAlive(victim)) {
            return;
        }
        boolean quit = round.quitting(victim);
        var death = summary.resolveDeath(event);
        death.broadcast();
        death.killer().ifPresentOrElse(killer -> {
            summary.awardKill(killer, victim, Defeat.OUT);
            if (!quit && kits.kit(killer) == Kit.STARTER && kits.kit(victim) == Kit.DIAMOND) {
                summary.moment(killer, ACHIEVEMENTS, "david-gegen-goliath", Placeholder.unparsed("player", victim.getName()));
            }
        }, () -> {
            if (!quit) {
                summary.awardCoins(victim, config.rewards().death());
            }
        });
        summary.death(victim);
        round.eliminate(victim);
        Tasks.later(plugin, 1L, () -> checkWinner(quit));
        round.respawn(victim, RESPAWN_DELAY_TICKS);
        refreshAll();
    }

    public void respawn(PlayerRespawnEvent event) {
        (isLobby() ? lobbySpawn() : arena.apply(LocationKey.SPECTATOR)).ifPresent(event::setRespawnLocation);
    }

    public void skipGameTimer(int remainingSeconds) {
        if (gameTimer != null) {
            gameTimer.remaining(remainingSeconds);
        }
    }

    @Override
    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::refreshScoreboard);
    }

    private void refreshScoreboard(Player player) {
        switch (round.phase()) {
            case LOBBY -> scoreboard.showLobby(player, kits.kit(player));
            case INGAME -> scoreboard.showIngame(player, secondsLeft());
            case ENDING -> scoreboard.showEnding(player, summary.winnerNames());
        }
    }

    /** Survival play changes the map, cake eaten among other things, so every round plays a copy of its own. */
    private void start() {
        copy.load(plugin).ifPresent(world -> arena = locations.in(world));
        round.enter(GamePhase.INGAME);
        protection = true;
        var spawns = spawns();
        int index = 0;
        for (var player : alivePlayers()) {
            PlayerReset.reset(player, GameMode.SURVIVAL);
            if (!spawns.isEmpty()) {
                player.teleport(spawns.get(index++ % spawns.size()));
            }
            player.getWorld().spawnParticle(Particle.LARGE_SMOKE, player.getLocation(), 5);
            maxHealth(player, INGAME_MAX_HEALTH);
            kits.kit(player).apply(player);
            config.combat().apply(player);
        }
        arena.apply(LocationKey.SPECTATOR).ifPresent(spawn -> round.spectators().forEach(player -> player.teleport(spawn)));
        refreshAll();
        applyWorldBorder(LocationKey.GAME_CENTER, config.worldBorder().ingameRadius());
        frozen = true;
        round.timer(RoundStart.freeze(plugin, config.countdowns().freeze(), round::players, Component.empty(), () -> {
            frozen = false;
            startProtection();
            startRoundTimer();
        }));
    }

    private void startProtection() {
        int seconds = config.countdowns().protection();
        announceProtection(seconds);
        protectionTimer = round.clock(new TimerBar(messages, "timer.protection", seconds), remaining -> {
            if (PROTECTION_ANNOUNCEMENTS.contains(remaining)) {
                announceProtection(remaining);
            }
            if (round.clockOnSidebar()) {
                refreshAll();
            }
        }, () -> {
            protection = false;
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("protection.over"));
            alivePlayers().forEach(player -> {
                Sounds.PVP_ENABLED.play(player);
                BlockcraftApi.get().notifications().important(player, PaperLanguage.messages(messages, player).get("protection.fight"));
            });
        });
    }

    private void announceProtection(int seconds) {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get(seconds == 1 ? "protection.ends-in-second" : "protection.ends-in",
                Formatter.number("seconds", seconds)));
    }

    /** Without boss bars the sidebar tells the time: the protection's while it lasts, then the round's. */
    private int secondsLeft() {
        if (protection && protectionTimer != null) {
            return protectionTimer.remaining();
        }
        return gameTimer == null ? config.countdowns().round() : gameTimer.remaining();
    }

    private void startRoundTimer() {
        int seconds = config.countdowns().round();
        int trackerAfter = config.countdowns().trackerAfter();
        gameTimer = round.clock(new TimerBar(messages, "timer.round", seconds), remaining -> {
            if (remaining == seconds - trackerAfter) {
                round.handOutTrackers(trackerAfter / SECONDS_PER_MINUTE, items::tracker);
            }
            round.announceEnd(remaining);
            if (round.clockOnSidebar()) {
                refreshAll();
            }
        }, () -> {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("game.draw"));
            endRound();
        });
    }

    /**
     * A win handed over by a leaving opponent earns no moments, so two accounts cannot farm them. A death asks a tick
     * later, so that everyone dying in the same tick is out first, and before the respawn, so that the dead respawn into
     * the ended round; when nobody is left, the round is a draw.
     */
    private void checkWinner(boolean opponentLeft) {
        if (!isIngame() || round.playerCount() > 1) {
            return;
        }
        if (round.playerCount() == 0) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("game.draw"));
        }
        for (var winner : alivePlayers()) {
            summary.awardWin(winner);
            if (opponentLeft) {
                continue;
            }
            if (summary.kills(winner) == 0) {
                summary.moment(winner, ACHIEVEMENTS, "pazifist");
            }
            if (Arrays.stream(winner.getInventory().getArmorContents()).allMatch(piece -> piece == null || piece.isEmpty())) {
                summary.moment(winner, ACHIEVEMENTS, "nackt");
            }
        }
        endRound();
    }

    private void endRound() {
        frozen = false;
        round.end();
        refreshAll();
    }

    private List<Location> spawns() {
        return LocationKey.spawns().stream().flatMap(key -> arena.apply(key).stream()).toList();
    }

    private void applyWorldBorder(LocationKey center, double radius) {
        if (!config.worldBorder().enabled()) {
            return;
        }
        (center == LocationKey.GAME_CENTER ? arena.apply(center) : locations.get(center)).ifPresent(location -> {
            var border = location.getWorld().getWorldBorder();
            border.setCenter(location);
            border.setSize(radius * 2);
        });
    }

    private static void maxHealth(Player player, double value) {
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(value);
        if (player.getHealth() > value) {
            player.setHealth(value);
        }
    }

    @Override
    public void close() {
        lobbyCountdown.cancel();
        round.stop();
    }
}
