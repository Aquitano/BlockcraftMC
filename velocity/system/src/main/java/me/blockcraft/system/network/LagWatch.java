package me.blockcraft.system.network;

import me.blockcraft.common.network.ServerRecord;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A server lags once its milliseconds per tick stayed above the limit for a while, and stops lagging with the first
 * poll below it. Time counts, not polls, because database notifications make discovery read the same heartbeat many
 * times between two of them. Changes stay pending until they are marked as announced.
 */
final class LagWatch {

    record Change(ServerRecord server, boolean lagging) {
    }

    private final double msptLimit;
    private final Duration sustained;
    private final Map<String, Instant> slowSince = new HashMap<>();
    private final Set<String> announcedLagging = new HashSet<>();

    LagWatch(double msptLimit, Duration sustained) {
        this.msptLimit = msptLimit;
        this.sustained = sustained;
    }

    /** Servers that went away are forgotten without a recovery, their heartbeat is gone and not their lag. */
    List<Change> poll(List<ServerRecord> alive, Instant now) {
        var names = alive.stream().map(ServerRecord::name).collect(Collectors.toSet());
        slowSince.keySet().retainAll(names);
        announcedLagging.retainAll(names);
        var changes = new ArrayList<Change>();
        for (var server : alive) {
            boolean slow = server.status().mspt() > msptLimit;
            if (slow) {
                slowSince.putIfAbsent(server.name(), now);
            } else {
                slowSince.remove(server.name());
            }
            var since = slowSince.get(server.name());
            boolean lagging = since != null && !now.isBefore(since.plus(sustained));
            if (lagging != announcedLagging.contains(server.name())) {
                changes.add(new Change(server, lagging));
            }
        }
        return changes;
    }

    void announced(List<Change> changes) {
        for (var change : changes) {
            if (change.lagging()) {
                announcedLagging.add(change.server().name());
            } else {
                announcedLagging.remove(change.server().name());
            }
        }
    }
}
