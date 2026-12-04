package me.blockcraft.sternenfront.combat;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.function.Predicate;

/**
 * The step a saber swing carries its hero forward. The server sets it as a velocity, which the anticheat expects the
 * client to take, and the client slides it out under ground friction. The step ends short of whatever would stop the
 * body on its way.
 */
final class Lunge {

    private static final double STEP = 0.25;
    /** On the ground a player keeps the block's slipperiness times this of their velocity each tick. */
    private static final double DRAG = 0.91;
    /**
     * A player standing still falls this far into the ground each tick. A velocity without it lifts them off the ground
     * for a tick, under air drag, and the step overshoots.
     */
    private static final double RESTING_FALL = -0.0784;

    private Lunge() {
    }

    /** How far {@code body} can move along {@code facing}, up to {@code distance}, while every step on the way is {@code clear}. */
    static double room(BoundingBox body, Vector facing, double distance, Predicate<BoundingBox> clear) {
        int steps = (int) Math.ceil(distance / STEP - 1e-9);
        double room = 0;
        for (int step = 1; step <= steps; step++) {
            double along = Math.min(step * STEP, distance);
            if (!clear.test(body.clone().shift(facing.clone().multiply(along)))) {
                break;
            }
            room = along;
        }
        return room;
    }

    /** The velocity that slides a grounded player {@code room} blocks along {@code facing} on a block of {@code slipperiness}. */
    static Vector velocity(Vector facing, double room, double slipperiness) {
        return facing.clone().multiply(room * (1 - slipperiness * DRAG)).setY(RESTING_FALL);
    }
}
