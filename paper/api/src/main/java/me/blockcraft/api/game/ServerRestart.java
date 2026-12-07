package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * The end of a round: announces the countdown, sends everyone back to a lobby a second before the end so nobody
 * is kicked, then stops the server for the orchestrator to bring it back fresh. The last second waits, a minute at
 * most, for the {@link me.blockcraft.api.task.DurableWrites} still trying to reach the database.
 */
public final class ServerRestart {

    private static final int ANNOUNCE_FROM = 5;
    private static final int RETURN_COUNTDOWN_SECONDS = 3;
    private static final int MINIMUM_SECONDS = 7;
    private static final int MOST_SAVING_SECONDS = 60;

    private ServerRestart() {
    }

    /** {@code beforeLeaving} runs right before everyone is sent away, for what the round still has to say. */
    public static Countdown start(Plugin plugin, Arena arena, int seconds, Runnable beforeLeaving) {
        return start(plugin, arena, seconds, beforeLeaving, () -> { }, remaining -> { });
    }

    /**
     * {@code untilLobby} runs every second while everyone is still here, and {@code returningIn} counts down the last
     * seconds to the lobby transfer, before the shutdown's final grace second.
     */
    public static Countdown start(Plugin plugin, Arena arena, int seconds, Runnable beforeLeaving, Runnable untilLobby,
                                  IntConsumer returningIn) {
        int duration = Math.max(MINIMUM_SECONDS, seconds);
        var writes = BlockcraftApi.get().writes();
        var saving = new AtomicInteger();
        var countdown = new Countdown(plugin);
        arena.announceRestart(duration);
        countdown.start(duration, remaining -> {
            if (remaining == 1 && writes.pending() && saving.getAndIncrement() < MOST_SAVING_SECONDS) {
                if (saving.get() == 1) {
                    arena.announceSaving();
                }
                untilLobby.run();
                countdown.remaining(2);
                return;
            }
            if (remaining >= 1 && remaining <= ANNOUNCE_FROM) {
                arena.announceRestart(remaining);
            }
            int secondsLeft = remaining - 1;
            if (secondsLeft >= 1) {
                untilLobby.run();
            }
            if (secondsLeft >= 1 && secondsLeft <= RETURN_COUNTDOWN_SECONDS) {
                returningIn.accept(secondsLeft);
            }
            if (remaining == 1) {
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
