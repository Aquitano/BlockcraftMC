package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * The waiting-lobby countdown every game shares: the {@link Arena} announces it in chat, the remaining seconds are
 * shown in a boss bar, the last five count down as a title and tick a note higher each second, and while fewer
 * than {@code players.min} are there the clock stays at its full value instead of running out. /start runs it down
 * to {@code countdown.start} seconds regardless, but a round never starts with fewer than {@link #ROUND_MINIMUM},
 * unless the /start that ran it down asked for a lower minimum.
 */
public final class LobbyCountdown implements Listener {

    /** Competitive rounds need two players; cooperative games can opt into a lower minimum. */
    public static final int ROUND_MINIMUM = 2;

    private static final Set<Integer> ANNOUNCE_AT = Set.of(60, 30, 15, 10, 5, 4, 3, 2, 1);
    private static final int AUDIBLE_FROM = 5;
    private static final Title.Times SECOND_TIMES = Title.Times.times(Duration.ZERO, Duration.ofMillis(500), Duration.ofMillis(250));

    private final Plugin plugin;
    private final Countdown countdown;
    private final Round round;
    private final int seconds;
    private final int minPlayers;
    private final int roundMinimum;
    private final int startSeconds;
    private final IntConsumer onSecond;
    private final Runnable onStart;
    private boolean forced;
    private int startMinimum;
    private boolean lastStartForced;
    private int lastStartMinimum;
    private final EnumMap<Language, BossBar> bars = new EnumMap<>(Language.class);

    public LobbyCountdown(Plugin plugin, Round round, GameConfig config, Runnable onStart) {
        this(plugin, round, config, remaining -> { }, onStart);
    }

    /** {@code onSecond} hears every second the clock actually runs down, not the ones it waits at full. */
    public LobbyCountdown(Plugin plugin, Round round, GameConfig config, IntConsumer onSecond, Runnable onStart) {
        this(plugin, round, config, ROUND_MINIMUM, onSecond, onStart);
    }

    public LobbyCountdown(Plugin plugin, Round round, GameConfig config, int roundMinimum, IntConsumer onSecond, Runnable onStart) {
        this.countdown = new Countdown(plugin);
        this.round = round;
        this.seconds = config.lobbySeconds();
        this.minPlayers = config.minPlayers();
        this.roundMinimum = Math.max(1, roundMinimum);
        this.startMinimum = this.roundMinimum;
        this.startSeconds = config.startSeconds();
        this.onSecond = onSecond;
        this.onStart = onStart;
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** Starts once enough players are there; calling it on every join is how a game keeps it going. */
    public void start() {
        updateBar(countdown.isRunning() ? countdown.remaining() : seconds);
        if (round.playerCount() >= minPlayers) {
            begin();
        }
    }

    /** /start: the clock runs down to {@code countdown.start} seconds, and the requester hears whether it did. */
    public void forceStart(Player requester) {
        forceStart(requester, roundMinimum);
    }

    /** /start that lets this round begin with as few as {@code minimum} players, such as staff trying a map alone. */
    public void forceStart(Player requester, int minimum) {
        String outcome;
        if (round.phase() != GamePhase.LOBBY) {
            outcome = "start.running";
        } else if (round.playerCount() < minimum) {
            outcome = "start.too-few";
        } else if (shorten(startSeconds)) {
            startMinimum = Math.max(1, minimum);
            outcome = "start.shortened";
        } else {
            outcome = "start.too-late";
        }
        round.arena().tell(requester, outcome);
    }

    /** Runs the clock down to {@code toSeconds} whatever the player count says; false if it is already there. */
    public boolean shorten(int toSeconds) {
        return runDown(toSeconds, true);
    }

    /** A full lobby runs the clock down to {@code toSeconds}, but it still waits at full while below {@code players.min}. */
    public boolean hurry(int toSeconds) {
        return runDown(toSeconds, false);
    }

    /** The lobby of a round that follows on the same server, whose players are seated already: as {@link #hurry}, said aloud. */
    public void reopen(int toSeconds) {
        hurry(toSeconds);
        if (round.playerCount() >= minPlayers) {
            round.arena().announceStart(Math.min(toSeconds, countdown.remaining()));
        }
    }

    private boolean runDown(int toSeconds, boolean force) {
        if (countdown.isRunning() && countdown.remaining() <= toSeconds) {
            return false;
        }
        forced |= force;
        updateBar(toSeconds);
        if (countdown.isRunning()) {
            countdown.remaining(toSeconds + 1);
        } else {
            countdown.start(toSeconds, this::tick, this::finish);
        }
        return true;
    }

    /** The round counts the leaver out during the quit; the waiting bar shows the new count a tick later. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (!bars.isEmpty() && !countdown.isRunning()) {
            Tasks.sync(plugin, () -> updateBar(seconds));
        }
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        showBar(event.getPlayer(), PaperLanguage.of(event.getPlayer()));
    }

    @EventHandler
    public void onLanguageChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) {
            showBar(event.getPlayer(), PaperLanguage.of(event.getPlayer()));
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        var player = event.getPlayer();
        var stored = BlockcraftApi.get().settings().get(player, PlayerSetting.LANGUAGE);
        showBar(player, Language.resolve(stored, event.locale()));
    }

    public boolean isRunning() {
        return countdown.isRunning();
    }

    public int remaining() {
        return countdown.remaining();
    }

    /** A player taking back their readiness only cancels an automatic start. */
    public void cancelUnlessForced() {
        if (!forced) {
            cancel();
        }
    }

    public void cancel() {
        forced = false;
        startMinimum = roundMinimum;
        countdown.cancel();
        hideBar();
    }

    private void begin() {
        if (countdown.isRunning()) {
            return;
        }
        forced = false;
        updateBar(seconds);
        if (!(plugin instanceof RoundScope scope && scope.reseating())) {
            round.arena().announceStart(seconds);
        }
        countdown.start(seconds, this::tick, this::finish);
    }

    private void tick(int remaining) {
        if (!forced && round.playerCount() < minPlayers) {
            countdown.remaining(seconds);
            updateBar(seconds);
            return;
        }
        updateBar(remaining);
        onSecond.accept(remaining);
        if (ANNOUNCE_AT.contains(remaining)) {
            round.arena().announceStart(remaining);
        }
        if (remaining > 0 && remaining <= AUDIBLE_FROM) {
            var title = Title.title(BlockcraftApi.get().messages().get("countdown.seconds", Formatter.number("seconds", remaining)),
                    Component.empty(), SECOND_TIMES);
            Bukkit.getOnlinePlayers().forEach(player -> BlockcraftApi.get().notifications().important(player, title));
            Sounds.countdownTick(remaining);
        }
    }

    private void updateBar(int remaining) {
        var messages = BlockcraftApi.get().messages();
        int missing = Math.max(0, minPlayers - round.playerCount());
        boolean waiting = !forced && missing > 0;
        float progress = waiting ? 1.0f : Math.clamp(remaining / (float) Math.max(seconds, 1), 0.0f, 1.0f);
        for (var language : Language.values()) {
            var catalog = messages.forLanguage(language);
            var label = waiting
                    ? catalog.get("countdown.waiting", Formatter.number("players", missing))
                    : catalog.get("countdown.starting", Formatter.number("seconds", remaining));
            bars.computeIfAbsent(language, ignored -> BossBar.bossBar(label, progress, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS))
                    .name(label).progress(progress);
        }
        Bukkit.getOnlinePlayers().forEach(player -> showBar(player, PaperLanguage.of(player)));
    }

    private void showBar(Player player, Language language) {
        bars.forEach((current, bar) -> {
            if (current == language) {
                player.showBossBar(bar);
            } else {
                player.hideBossBar(bar);
            }
        });
    }

    private void hideBar() {
        bars.values().forEach(Bukkit.getServer()::hideBossBar);
        bars.clear();
    }

    /**
     * The round could not start when the countdown ran out, such as with no map ready to load: it runs down to
     * {@code countdown.start} again, and a start someone forced stays forced, with as few players as it allowed.
     */
    public void retry() {
        retry(startSeconds);
    }

    /** As {@link #retry()}, running down to {@code seconds}, such as for a game whose vote must stay closed. */
    public void retry(int seconds) {
        boolean wasForced = lastStartForced;
        startMinimum = lastStartMinimum;
        if (!runDown(Math.max(1, seconds), wasForced)) {
            start();
        }
    }

    /** A forced countdown may run out after players left; below the round's minimum it waits again. */
    private void finish() {
        lastStartForced = forced;
        lastStartMinimum = startMinimum;
        forced = false;
        int minimum = startMinimum;
        startMinimum = roundMinimum;
        hideBar();
        if (round.playerCount() < minimum) {
            round.arena().announceCancelled();
            start();
            return;
        }
        onStart.run();
    }
}
