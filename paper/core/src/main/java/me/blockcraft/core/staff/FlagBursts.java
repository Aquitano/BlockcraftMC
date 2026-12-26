package me.blockcraft.core.staff;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * The distinct players each Grim check flagged within the window. A player counts once their violation level for the
 * check reaches {@code minViolations}, since single flags from a lag spike come from every player all the time.
 */
public final class FlagBursts {

    private final int players;
    private final double minViolations;
    private final Duration window;
    private final Map<String, Map<UUID, Instant>> flagged = new HashMap<>();
    private final Map<String, Instant> reported = new HashMap<>();

    public FlagBursts(int players, double minViolations, Duration window) {
        this.players = players;
        this.minViolations = minViolations;
        this.window = window;
    }

    /** How many players the check flagged when this flag makes it a burst, at most once per check within the window. */
    public synchronized OptionalInt flag(String check, UUID player, double violations, Instant now) {
        if (violations < minViolations) {
            return OptionalInt.empty();
        }
        var since = now.minus(window);
        var recent = flagged.computeIfAbsent(check, ignored -> new HashMap<>());
        recent.put(player, now);
        recent.values().removeIf(at -> at.isBefore(since));
        if (recent.size() < players || !reported.getOrDefault(check, Instant.MIN).isBefore(since)) {
            return OptionalInt.empty();
        }
        reported.put(check, now);
        return OptionalInt.of(recent.size());
    }
}
