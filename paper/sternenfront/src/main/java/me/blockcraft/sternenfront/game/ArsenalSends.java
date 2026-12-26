package me.blockcraft.sternenfront.game;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** When each player's {@code Hello} was last answered with the arsenal, so one that comes right after gets no second copy. */
final class ArsenalSends {

    /**
     * A quarter of the second the mod waits between its own Hellos, so its retry is answered even when it arrives three
     * quarters of a second early. Real time, because a lagging server's ticks say nothing about the mod's clock.
     */
    private static final long GAP_NANOS = Duration.ofMillis(250).toNanos();

    private final Map<UUID, Long> answeredAt = new HashMap<>();

    /** Whether a {@code Hello} at {@code nanos} gets the arsenal; it then counts as answered. */
    boolean answers(UUID player, long nanos) {
        var last = answeredAt.get(player);
        if (last != null && nanos - last < GAP_NANOS) {
            return false;
        }
        answeredAt.put(player, nanos);
        return true;
    }

    void forget(UUID player) {
        answeredAt.remove(player);
    }
}
