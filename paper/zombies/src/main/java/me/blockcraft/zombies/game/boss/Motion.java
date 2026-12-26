package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each fighter stood over the last few ticks, since the server cannot read a player's velocity: how fast they
 * move, so a move can aim where they will be, how far they darted, so a boss sees a dodge, and how high their feet were,
 * so a low sweep passes beneath a jump.
 */
final class Motion {

    /** Enough to read a dodge over the 6 ticks it takes. */
    static final int SAMPLES = 7;
    /** The pace is the average over this many samples, which follows a turn sooner than all of them would. */
    private static final int PACE_SAMPLES = 5;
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

    /** Blocks a tick, averaged over the last samples; none for someone just seen. */
    Vector velocity(UUID id) {
        var track = tracks.get(id);
        int ticks = track == null ? 0 : Math.min(track.count, PACE_SAMPLES) - 1;
        return ticks < 1 ? new Vector() : moved(id, ticks).multiply(1.0 / ticks);
    }

    /** How far they moved over the last {@code ticks}, or since they were first seen or teleported if that is sooner. */
    Vector moved(UUID id, int ticks) {
        var track = tracks.get(id);
        if (track == null || track.count < 2 || ticks < 1) {
            return new Vector();
        }
        int from = Math.floorMod(track.newest - Math.min(ticks, track.count - 1), SAMPLES);
        return new Vector(track.x[track.newest] - track.x[from], track.y[track.newest] - track.y[from], track.z[track.newest] - track.z[from]);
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
