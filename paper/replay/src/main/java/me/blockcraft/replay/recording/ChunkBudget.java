package me.blockcraft.replay.recording;

import me.blockcraft.replay.recording.MatchRecorder.ChunkKey;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * The chunks a recording has taken in. The play area's chunks have their slots reserved, so the chunks around the
 * players can never crowd the map out; once the rest is spent, a chunk outside the area is skipped, and a round
 * without a play area ends at the limit instead.
 */
final class ChunkBudget {

    enum Admission { ADDED, SKIPPED, FULL }

    private final int limit;
    private final Set<ChunkKey> area;
    private final Set<ChunkKey> known = new HashSet<>();
    private int outside;

    ChunkBudget(int limit, Collection<ChunkKey> area) {
        this.limit = limit;
        this.area = Set.copyOf(area);
    }

    boolean knows(ChunkKey key) {
        return known.contains(key);
    }

    Admission admit(ChunkKey key) {
        boolean inArea = area.contains(key);
        if (!inArea && area.size() + outside >= limit) {
            return area.isEmpty() ? Admission.FULL : Admission.SKIPPED;
        }
        if (known.add(key) && !inArea) { outside++; }
        return Admission.ADDED;
    }

    void forget(ChunkKey key) {
        if (known.remove(key) && !area.contains(key)) { outside--; }
    }
}
