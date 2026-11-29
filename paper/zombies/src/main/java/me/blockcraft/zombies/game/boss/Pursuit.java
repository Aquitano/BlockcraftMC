package me.blockcraft.zombies.game.boss;

/**
 * Whether a chasing boss gains on the fighters. One that has come no block closer to the nearest of them for its whole
 * patience cannot walk up to where they stand, out of its way or out of its sight, and has to reach them otherwise.
 */
public final class Pursuit {

    private static final double STEP = 1;

    private final int patienceTicks;
    private double closest = Double.POSITIVE_INFINITY;
    private int since;

    public Pursuit(int patienceTicks, int tick) {
        this.patienceTicks = patienceTicks;
        this.since = tick;
    }

    /** Counts afresh from {@code tick}, as after a move. */
    public void restart(int tick) {
        closest = Double.POSITIVE_INFINITY;
        since = tick;
    }

    /** Notes how far the nearest fighter stands; whether the boss has gained nothing on them for its whole patience. */
    public boolean stalled(int tick, double distance) {
        if (distance <= closest - STEP) {
            closest = distance;
            since = tick;
            return false;
        }
        return tick - since >= patienceTicks;
    }
}
