package me.blockcraft.sternenfront.game;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** When each player's mod last got the arsenal, so a {@code Hello} that comes right after it gets no second copy. */
final class ArsenalSends {

    /** Shorter than the 20 ticks the mod waits between its own Hellos, so its retry is always answered. */
    private static final int GAP_TICKS = 10;

    private final Map<UUID, Long> sentAt = new HashMap<>();

    boolean due(UUID player, long tick) {
        var last = sentAt.get(player);
        return last == null || tick - last >= GAP_TICKS;
    }

    void sent(UUID player, long tick) {
        sentAt.put(player, tick);
    }

    void forget(UUID player) {
        sentAt.remove(player);
    }
}
