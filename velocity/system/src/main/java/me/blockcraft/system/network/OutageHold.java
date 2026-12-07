package me.blockcraft.system.network;

import me.blockcraft.common.network.ServerRecord;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Nobody writes a heartbeat while the database is unreachable, so the first reads after an outage find every server
 * stale. For {@code window} after reads succeed again, a server listed before that is missing only because its
 * heartbeat went stale keeps its last entry, which gives the heartbeats time to resume. A server whose row was deleted
 * meanwhile stopped cleanly and is dropped as usual.
 */
final class OutageHold {

    private final Duration window;
    private final InstantSource clock;
    private Map<String, ServerRecord> listed = Map.of();
    private boolean readFailed;
    private Instant holdUntil = Instant.MIN;

    OutageHold(Duration window, InstantSource clock) {
        this.window = window;
        this.clock = clock;
    }

    void readFailed() {
        readFailed = true;
    }

    /**
     * What the directory lists after a successful read: the servers read {@code alive} and the ones held. A server in
     * {@code notHeld}, such as an unreadable row or a quiet server that left its ping unanswered, is never held.
     * {@code rows} names every server that still has a row and is read only while a missing server could be held.
     */
    List<ServerRecord> list(List<ServerRecord> alive, Set<String> notHeld, Supplier<Set<String>> rows) {
        var now = clock.instant();
        if (readFailed) {
            readFailed = false;
            holdUntil = now.plus(window);
        }
        var aliveNames = alive.stream().map(ServerRecord::name).collect(Collectors.toSet());
        var missing = listed.values().stream()
                .filter(server -> !aliveNames.contains(server.name()) && !notHeld.contains(server.name())).toList();
        var listing = new ArrayList<>(alive);
        if (!missing.isEmpty() && now.isBefore(holdUntil)) {
            var present = rows.get();
            missing.stream().filter(server -> present.contains(server.name())).forEach(listing::add);
        }
        listed = listing.stream().collect(Collectors.toUnmodifiableMap(ServerRecord::name, Function.identity()));
        return List.copyOf(listing);
    }
}
