package me.blockcraft.zombies.game;

import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Whether the lift may leave: every fighter on their feet stands on its platform for a whole countdown, and anyone
 * stepping off stops it until all are back. The downed and whoever left the run hold nobody up.
 */
final class Boarding {

    /** How many of those {@code needed} are {@code aboard}, and the countdown's ticks {@code left} while everyone is. */
    record State(int aboard, int needed, OptionalInt left) {

        boolean counting() {
            return left.isPresent();
        }

        boolean leaves() {
            return left.isPresent() && left.getAsInt() <= 0;
        }
    }

    private final int countdownTicks;
    private int since = -1;

    Boarding(int countdownTicks) {
        this.countdownTicks = countdownTicks;
    }

    /** {@code standing} are the fighters on their feet, {@code aboard} whoever stands on the platform. */
    State check(Set<UUID> standing, Set<UUID> aboard, int tick) {
        int on = (int) standing.stream().filter(aboard::contains).count();
        if (standing.isEmpty() || on < standing.size()) {
            since = -1;
            return new State(on, standing.size(), OptionalInt.empty());
        }
        if (since < 0) {
            since = tick;
        }
        return new State(on, on, OptionalInt.of(Math.max(0, countdownTicks - (tick - since))));
    }
}
