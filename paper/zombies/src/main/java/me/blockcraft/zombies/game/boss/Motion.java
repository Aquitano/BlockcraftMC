package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each fighter stood over the last few ticks, since the server cannot read a player's velocity: how fast they
 * move, so a move can aim where they will be, and how high their feet were, so a low sweep passes beneath a jump.
 */
final class Motion {

    static final int SAMPLES = 5;
    /** Farther in one tick than any player runs or jumps: a teleport, such as into a boss's grip. */
    private static final double TELEPORT = 1.2;

    private static final class Track {
        final double[] x = new double[SAMPLES];
        final double[] y = new double[SAMPLES];
        final double[] z = new double[SAMPLES];
        int count;
        int newest = -1;
        int tick;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();

    void sample(UUID id, double x, double y, double z, int tick) {
        var track = tracks.computeIfAbsent(id, ignored -> new Track());
        if (track.count > 0 && (tick - track.tick > 1 || Math.abs(x - track.x[track.newest]) + Math.abs(y - track.y[track.newest])
                + Math.abs(z - track.z[track.newest]) > TELEPORT)) {
            track.count = 0;
        }
        track.newest = (track.newest + 1) % SAMPLES;
        track.x[track.newest] = x;
        track.y[track.newest] = y;
        track.z[track.newest] = z;
        track.count = Math.min(SAMPLES, track.count + 1);
        track.tick = tick;
    }

    /** Blocks a tick, averaged over the samples; none for someone just seen. */
    Vector velocity(UUID id) {
        var track = tracks.get(id);
        if (track == null || track.count < 2) {
            return new Vector();
        }
        int oldest = Math.floorMod(track.newest - track.count + 1, SAMPLES);
        double ticks = track.count - 1;
        return new Vector((track.x[track.newest] - track.x[oldest]) / ticks, (track.y[track.newest] - track.y[oldest]) / ticks,
                (track.z[track.newest] - track.z[oldest]) / ticks);
    }

    /** Where someone at {@code feet} stands after {@code ticks} more at their pace across the floor. */
    Vector lead(UUID id, Vector feet, int ticks) {
        return ticks <= 0 ? feet.clone() : feet.clone().add(velocity(id).setY(0).multiply(ticks));
    }

    /** The highest their feet stood over the last {@code samples} ticks, or {@code fallback} for someone unseen. */
    double highest(UUID id, int samples, double fallback) {
        var track = tracks.get(id);
        if (track == null || track.count == 0) {
            return fallback;
        }
        double highest = Double.NEGATIVE_INFINITY;
        for (int back = 0; back < Math.min(samples, track.count); back++) {
            highest = Math.max(highest, track.y[Math.floorMod(track.newest - back, SAMPLES)]);
        }
        return highest;
    }

    void retain(Collection<UUID> ids) {
        tracks.keySet().retainAll(ids);
    }
}
