package me.blockcraft.api.task;

import me.blockcraft.common.db.DatabaseException;
import org.bukkit.plugin.Plugin;
import org.slf4j.Logger;

import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Writes a player would miss if a short outage of the database dropped them, such as what a round paid and booked;
 * {@link me.blockcraft.api.game.ServerRestart} waits for them before it stops the server. A write that found no free
 * connection never reached the database, so it is tried again after 1, 2, 4 and 8 seconds and then every 10 while
 * BlockcraftAPI is enabled, for a minute of pauses at most, which also caps how many writes can wait at once. Any other
 * failure is thrown on at once: the statement may have committed, and these writes add to a total.
 */
public final class DurableWrites {

    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private static final List<Duration> PAUSES = List.of(Duration.ofSeconds(1), Duration.ofSeconds(2),
            Duration.ofSeconds(4), Duration.ofSeconds(8));
    private static final Duration LONGEST_PAUSE = Duration.ofSeconds(10);
    private static final Duration GIVE_UP_AFTER = Duration.ofMinutes(1);

    private final BooleanSupplier enabled;
    private final Logger logger;
    private final Predicate<RuntimeException> neverSent;
    private final Pause pause;
    private final AtomicInteger pending = new AtomicInteger();

    public DurableWrites(Plugin plugin) {
        this(plugin::isEnabled, plugin.getSLF4JLogger(), DurableWrites::noConnection, Thread::sleep);
    }

    DurableWrites(BooleanSupplier enabled, Logger logger, Predicate<RuntimeException> neverSent, Pause pause) {
        this.enabled = enabled;
        this.logger = logger;
        this.neverSent = neverSent;
        this.pause = pause;
    }

    /**
     * Wrap a write where it is decided, on the main thread, since it counts as pending from then on; run what this
     * returns once, off the main thread, where it blocks through the pauses.
     */
    public <T> Supplier<T> retrying(Supplier<T> write) {
        pending.incrementAndGet();
        return () -> settle(write);
    }

    public Runnable retrying(Runnable write) {
        pending.incrementAndGet();
        return () -> settle(() -> {
            write.run();
            return null;
        });
    }

    /** Whether a write wrapped so far has neither landed nor failed yet. */
    public boolean pending() {
        return pending.get() > 0;
    }

    private <T> T settle(Supplier<T> write) {
        try {
            return attempt(write);
        } finally {
            pending.decrementAndGet();
        }
    }

    private <T> T attempt(Supplier<T> write) {
        var waited = Duration.ZERO;
        for (int attempt = 0; ; attempt++) {
            try {
                return write.get();
            } catch (RuntimeException failure) {
                var wait = attempt < PAUSES.size() ? PAUSES.get(attempt) : LONGEST_PAUSE;
                waited = waited.plus(wait);
                if (!neverSent.test(failure) || !enabled.getAsBoolean() || waited.compareTo(GIVE_UP_AFTER) > 0) {
                    throw failure;
                }
                logger.warn("No database connection for a write, trying again in {} s: {}", wait.toSeconds(), failure.getMessage());
                if (!paused(wait) || !enabled.getAsBoolean()) {
                    throw failure;
                }
            }
        }
    }

    private boolean paused(Duration wait) {
        try {
            pause.sleep(wait);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Hikari's {@code getConnection} timed out, so the statement was never sent. */
    private static boolean noConnection(RuntimeException failure) {
        return failure instanceof DatabaseException && failure.getCause() instanceof SQLTransientConnectionException;
    }
}
