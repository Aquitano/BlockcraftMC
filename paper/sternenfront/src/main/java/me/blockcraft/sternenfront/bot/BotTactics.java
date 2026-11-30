package me.blockcraft.sternenfront.bot;

import org.bukkit.util.Vector;

/** When a bot spends its class's abilities, apart from the world it reads. */
final class BotTactics {

    private static final double SAFE_MARGIN = 1;
    private static final double LONGEST_THROW = 18;
    // A dropped item's flight: gravity a tick, air drag, and the drag of stone, which most maps are built of.
    private static final double GRAVITY = 0.04;
    private static final double DRAG = 0.98;
    private static final double GROUND_DRAG = 0.6 * DRAG;
    private static final double LOWEST_THROW = Math.toRadians(-60);
    /** About where a throw of grenade speed flies farthest, so every angle below it lands the nearer the lower. */
    private static final double HIGHEST_THROW = Math.toRadians(30);
    private static final int SEARCH_STEPS = 24;
    private static final double CLOSEST_WALL = 6;
    private static final double FARTHEST_WALL = 24;

    private BotTactics() {
    }

    /** Rooting itself only pays where it stands anyway, with something to shoot and a gun and body fit to stay. */
    static boolean sieges(boolean holdingPost, boolean enemyInRange, boolean venting, boolean wounded) {
        return holdingPost && enemyInRange && !venting && !wounded;
    }

    /** A guard stands on its attacked post's point unless it is wounded or venting and has cover to wait behind. */
    static boolean contests(boolean covered, boolean wounded, boolean venting) {
        return !covered || !wounded && !venting;
    }

    /**
     * A bot that sees an enemy, or saw one a moment ago, fights it from cover close by, unless it is too hurt or hot to
     * peek or committed to a run: its bound, a flank, a push or a fall-back.
     */
    static boolean fightsFromCover(boolean contact, boolean fit, boolean committed) {
        return contact && fit && !committed;
    }

    /**
     * A bot out at its peek fires at where its enemy went out of sight when it is {@code smart}, so the enemy's next peek
     * meets fire: a burst of {@code burst} shots a peek, {@code fired} of them so far, not a stream that overheats its gun.
     */
    static boolean suppressesFromPeek(boolean smart, boolean peeking, boolean remembering, int fired, int burst) {
        return smart && peeking && remembering && fired < burst;
    }

    /**
     * At an enemy dug in, in a post or out of sight behind cover, far enough off that the blast spares the thrower,
     * since it would hurt them too.
     */
    static boolean throwsAt(boolean dugIn, double distance, double blastRadius) {
        return dugIn && distance > blastRadius + SAFE_MARGIN && distance <= LONGEST_THROW;
    }

    /** Where the bot holds its ground under fire with nothing to hide behind, against an enemy too close to ignore. */
    static boolean raisesWall(boolean holdingGround, boolean covered, double threatDistance) {
        return holdingGround && !covered && threatDistance >= CLOSEST_WALL && threatDistance <= FARTHEST_WALL;
    }

    /**
     * The direction a throw of {@code speed} blocks per tick, which rises by {@code lift} more, takes to come to rest
     * {@code toTarget} away by the time its {@code fuseTicks} run out: thrown down at the floor for a near target, up
     * for a far one.
     */
    static Vector lob(Vector toTarget, double speed, double lift, int fuseTicks) {
        var level = toTarget.clone().setY(0);
        double distance = level.length();
        if (distance == 0) {
            return new Vector(0, 1, 0);
        }
        double low = LOWEST_THROW;
        double high = HIGHEST_THROW;
        for (int step = 0; step < SEARCH_STEPS; step++) {
            double angle = (low + high) / 2;
            if (rest(angle, speed, lift, toTarget.getY(), fuseTicks) < distance) {
                low = angle;
            } else {
                high = angle;
            }
        }
        double angle = (low + high) / 2;
        return level.multiply(Math.cos(angle) / distance).setY(Math.sin(angle));
    }

    /** How far a throw at {@code angle} has carried, on level ground {@code drop} below the hand, after {@code ticks}. */
    static double rest(double angle, double speed, double lift, double drop, int ticks) {
        double across = speed * Math.cos(angle);
        double up = speed * Math.sin(angle) + lift;
        double carried = 0;
        double height = 0;
        for (int tick = 0; tick < ticks; tick++) {
            up -= GRAVITY;
            carried += across;
            height += up;
            boolean grounded = up < 0 && height <= drop;
            if (grounded) {
                height = drop;
                up = 0;
            }
            across *= grounded ? GROUND_DRAG : DRAG;
            up *= DRAG;
        }
        return carried;
    }
}
