package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The end of a round: announces the way back to the lobby once and counts it down in a boss bar, sends everyone back
 * to a lobby, then stops the server a second later, so nobody is kicked, for the orchestrator to bring it back fresh.
 * The transfer waits, a minute at most, for the {@link me.blockcraft.api.task.DurableWrites} still trying to reach the
 * database.
 */
public final class ServerRestart {

    private static final int RETURN_COUNTDOWN_SECONDS = 3;
    private static final int MINIMUM_SECONDS = 7;
    private static final int SHUTDOWN_GRACE_SECONDS = 1;
    private static final int MOST_SAVING_SECONDS = 60;

    private ServerRestart() {
    }

    /** {@code beforeLeaving} runs right before everyone is sent away, for what the round still has to say. */
    public static Countdown start(Plugin plugin, Arena arena, int seconds, Runnable beforeLeaving) {
        return start(plugin, arena, seconds, bar -> { }, beforeLeaving, () -> { }, remaining -> { });
    }

    /**
     * {@code owner} takes the boss bar, to hide it from whoever leaves early and from everyone if the countdown stops;
     * {@code untilLobby} runs every second while everyone is still here, and {@code returningIn} counts down the last
     * seconds to the lobby transfer, before the shutdown's final grace second.
     */
    public static Countdown start(Plugin plugin, Arena arena, int seconds, Consumer<TimerBar> owner, Runnable beforeLeaving,
                                  Runnable untilLobby, IntConsumer returningIn) {
        int duration = Math.max(MINIMUM_SECONDS, seconds);
        int lobbyIn = duration - SHUTDOWN_GRACE_SECONDS;
        arena.announceRestart(lobbyIn);
        var bar = new TimerBar(BlockcraftApi.get().messages(), "arena.restart-bar", lobbyIn);
        owner.accept(bar);
        bar.update(lobbyIn);
        var writes = BlockcraftApi.get().writes();
        var saving = new AtomicInteger();
        var countdown = new Countdown(plugin);
        countdown.start(duration, remaining -> {
            if (remaining == SHUTDOWN_GRACE_SECONDS && writes.pending()
                    && saving.getAndIncrement() < MOST_SAVING_SECONDS) {
                if (saving.get() == 1) {
                    bar.hide();
                    arena.announceSaving();
                }
                untilLobby.run();
                countdown.remaining(SHUTDOWN_GRACE_SECONDS + 1);
                return;
            }
            int secondsLeft = remaining - SHUTDOWN_GRACE_SECONDS;
            if (secondsLeft >= 1) {
                bar.update(secondsLeft);
                untilLobby.run();
            }
            if (secondsLeft >= 1 && secondsLeft <= RETURN_COUNTDOWN_SECONDS) {
                returningIn.accept(secondsLeft);
            }
            if (secondsLeft == 0) {
                bar.hide();
                beforeLeaving.run();
                Bukkit.getOnlinePlayers().forEach(player -> ProxyMessaging.hub(plugin, player));
            }
        }, Bukkit::shutdown);
        return countdown;
    }

    /** Stops an empty server after {@code idle-restart-minutes}; with players online it looks again as long after. */
    public static void whenIdle(Plugin plugin, int idleRestartMinutes) {
        int seconds = Math.max(1, idleRestartMinutes) * 60;
        whenIdle(plugin, seconds, seconds);
    }

    private static void whenIdle(Plugin plugin, int idleSeconds, int retrySeconds) {
        Tasks.later(plugin, idleSeconds * 20L, () -> {
            if (Bukkit.getOnlinePlayers().isEmpty()) {
                Bukkit.shutdown();
            } else {
                whenIdle(plugin, retrySeconds, retrySeconds);
            }
        });
    }
}
