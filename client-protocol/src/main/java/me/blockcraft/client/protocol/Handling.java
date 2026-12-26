package me.blockcraft.client.protocol;

import java.util.OptionalInt;

/**
 * How a blaster behaves in the hands: aim opens up on the move, in the air and with a hot barrel, tightens at the sights
 * and settles to nothing in a long rifle's scope, and a sprint keeps the gun down for a moment after it ends.
 */
public final class Handling {

    private Handling() {
    }

    /**
     * Spread multiplies by {@code moving}, {@code aiming} and {@code airborne} and grows by {@code hot} times the heat;
     * in a scope it shrinks to nothing over {@code settleTicks}; the gun stays down for {@code sprintRecoveryTicks}
     * after a sprint.
     */
    public record Factors(double moving, double aiming, double airborne, double hot, int settleTicks, int sprintRecoveryTicks) {

        /** Whether a gun whose holder last sprinted at {@code sprintedAt} is still coming up at {@code tick}. */
        public boolean lowered(long sprintedAt, long tick) {
            return tick - sprintedAt <= sprintRecoveryTicks;
        }
    }

    /** How the shooter stands, and for how many ticks they have looked through a scope, if they do. */
    public record Posture(boolean moving, boolean aiming, boolean airborne, OptionalInt scopedTicks) {

        public static Posture walking(boolean moving) {
            return new Posture(moving, false, false, OptionalInt.empty());
        }
    }

    /** The largest sideways deviation per block of a gun with {@code base} spread, held in {@code posture} at {@code heat}. */
    public static double spread(double base, Factors factors, Posture posture, double heat) {
        double unsettled = posture.scopedTicks().stream().mapToDouble(ticks -> 1 - Math.min(1, ticks / (double) factors.settleTicks()))
                .findFirst().orElse(1);
        return base * (posture.moving() ? factors.moving() : 1) * (posture.aiming() ? factors.aiming() : 1)
                * (posture.airborne() ? factors.airborne() : 1) * (1 + Math.clamp(heat, 0, 1) * factors.hot()) * unsettled;
    }
}
