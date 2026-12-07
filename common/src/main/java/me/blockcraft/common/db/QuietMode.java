package me.blockcraft.common.db;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Whether this process leaves the database alone. It goes {@link State#QUIET} once it has had no players for
 * {@code quietAfter}, so a hosted database that suspends while idle can, and {@link State#ACTIVE} again as soon as a
 * player is there. Observers hear every change in order, on the thread that reported it, and must not block.
 */
public final class QuietMode {

    public enum State { ACTIVE, QUIET }

    private final Duration quietAfter;
    private final List<Consumer<State>> observers = new CopyOnWriteArrayList<>();
    private volatile State state = State.ACTIVE;
    private Optional<Instant> emptySince = Optional.empty();

    /** A {@code quietAfter} of zero or less keeps the process active. */
    public QuietMode(Duration quietAfter) {
        this.quietAfter = quietAfter;
    }

    public boolean quiet() {
        return state == State.QUIET;
    }

    public void subscribe(Consumer<State> observer) {
        observers.add(observer);
    }

    /** {@code task} for a timer: it is skipped while the process is quiet. */
    public Runnable whileActive(Runnable task) {
        return () -> {
            if (!quiet()) {
                task.run();
            }
        };
    }

    /** Whether a player is here, or on the way in, at {@code now}. */
    public synchronized void observe(boolean occupied, Instant now) {
        if (occupied) {
            emptySince = Optional.empty();
            move(State.ACTIVE);
            return;
        }
        var since = emptySince.orElse(now);
        emptySince = Optional.of(since);
        if (quietAfter.isPositive() && !now.isBefore(since.plus(quietAfter))) {
            move(State.QUIET);
        }
    }

    private void move(State next) {
        if (state != next) {
            state = next;
            observers.forEach(observer -> observer.accept(next));
        }
    }
}
