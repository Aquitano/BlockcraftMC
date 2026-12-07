package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;

import java.util.OptionalDouble;

/**
 * Who stands inside a move's zone. Zones lie flat on the floor at the height of their centre and reach fighters up to
 * {@link #REACH} blocks above or below it, so a fighter on a gallery over the boss stays out of a slam.
 */
public final class Geometry {

    static final double REACH = 2.5;
    /** How far above their floor a fighter's feet must be for a shockwave to pass beneath them. */
    static final double JUMPED = 0.4;
    /**
     * A shockwave strikes where it was drawn this many ticks before, so a fighter who jumps as the ring reaches them on
     * their screen clears it although the jump reaches the server later.
     */
    static final int WAVE_LAG = 2;
    private static final double RING_WIDTH = 0.6;
    private static final double GRAVITY = 0.08;
    private static final double FALL_DRAG = 0.98;
    private static final double AIR_DRAG = 0.91;

    private Geometry() {
    }

    /** The flat direction a body turned to {@code yaw} faces. */
    public static Vector facing(float yaw) {
        double radians = Math.toRadians(yaw);
        return new Vector(-Math.sin(radians), 0, Math.cos(radians));
    }

    public static float yaw(Vector direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ()));
    }

    /** Turns from {@code from} towards {@code to}, the short way round, by at most {@code step} degrees. */
    public static float turn(float from, float to, double step) {
        double delta = wrap(to - from);
        return (float) wrap(from + Math.clamp(delta, -step, step));
    }

    /** An angle in degrees brought into [-180, 180). */
    static double wrap(double degrees) {
        return ((degrees + 180) % 360 + 360) % 360 - 180;
    }

    public static boolean inCircle(Vector center, double radius, Vector feet) {
        return level(center, feet) && flat(center, feet) <= radius;
    }

    /** Within {@code angle} degrees either side of {@code facing}, up to {@code range}; one standing in the apex counts too. */
    public static boolean inCone(Vector apex, Vector facing, double angle, double range, Vector feet) {
        double distance = flat(apex, feet);
        if (!level(apex, feet) || distance > range) {
            return false;
        }
        return distance < 0.5 || angleTo(facing, feet.clone().subtract(apex)) <= angle;
    }

    /**
     * Within {@code range} of {@code apex} and between the bearings {@code fromYaw} and {@code toYaw}, turning the way
     * yaw grows: the stretch a sweeping blade crosses in one tick. One standing in the apex counts too.
     */
    public static boolean inSector(Vector apex, double fromYaw, double toYaw, double range, Vector feet) {
        double distance = flat(apex, feet);
        if (!level(apex, feet) || distance > range) {
            return false;
        }
        if (distance < 0.5) {
            return true;
        }
        double along = ((yaw(feet.clone().subtract(apex)) - fromYaw) % 360 + 360) % 360;
        return along <= toYaw - fromYaw + 1e-6;
    }

    /** Beyond {@code safe} yet within {@code radius} of {@code center} across the floor, whatever the height. */
    public static boolean inFlare(Vector center, double safe, double radius, Vector feet) {
        double distance = flat(center, feet);
        return distance >= safe && distance <= radius;
    }

    /**
     * How far round a blade sweeping {@code angle} degrees either side of the facing it struck at has come after
     * {@code step} of its {@code ticks}, in degrees off that facing: on with the boss's turn of {@code turned} since the
     * strike, never back from {@code from}, never past the cone it showed, and at its far edge by the last tick.
     */
    static double blade(double from, double turned, double angle, int step, int ticks) {
        return step >= ticks ? angle : Math.clamp(turned - angle + 2 * angle * step / ticks, from, angle);
    }

    /** Along the {@code length} from {@code start} in {@code direction}, no more than {@code width} to either side. */
    public static boolean inLane(Vector start, Vector direction, double length, double width, Vector feet) {
        var flat = direction.clone().setY(0);
        if (!level(start, feet) || flat.lengthSquared() == 0) {
            return false;
        }
        flat.normalize();
        double dx = feet.getX() - start.getX();
        double dz = feet.getZ() - start.getZ();
        double along = dx * flat.getX() + dz * flat.getZ();
        double across = Math.abs(dx * flat.getZ() - dz * flat.getX());
        return along >= -width && along <= length + width && across <= width;
    }

    /**
     * How far out a shockwave that runs to {@code radius} over {@code ticks} is drawn {@code step} ticks after the
     * stomp: at an even pace, reaching its radius {@link #WAVE_LAG} ticks before its last.
     */
    static double waveDrawn(double radius, int ticks, int step) {
        return radius * Math.clamp(step / (double) (ticks - lag(ticks)), 0, 1);
    }

    /** Where it strikes then: where it was drawn {@link #WAVE_LAG} ticks before, out to its radius on its last tick. */
    static double waveStruck(double radius, int ticks, int step) {
        return waveDrawn(radius, ticks, step - lag(ticks));
    }

    /** How far either side of its ring a shockwave strikes: half its run a tick, so it passes nobody by between ticks. */
    static double waveBand(double radius, int ticks) {
        return Math.max(RING_WIDTH, radius / (ticks - lag(ticks)) / 2);
    }

    /** A wave too short to trail its ring by the whole lag trails it by as much as it can and still strikes its radius. */
    private static int lag(int ticks) {
        return Math.clamp(ticks - 1, 0, WAVE_LAG);
    }

    /** On the band {@code width} either side of a ring of {@code radius} on its floor; whether they jumped it is {@link #jumped}. */
    public static boolean onRing(Vector center, double radius, double width, Vector feet) {
        return level(center, feet) && Math.abs(flat(center, feet) - radius) <= width;
    }

    /** Whether feet at height {@code feet} are more than {@code clearance} above their own floor at {@code floor}, jumping a low blow. */
    static boolean jumped(double feet, double floor, double clearance) {
        return feet - floor > clearance;
    }

    /** How far {@code moved} goes sideways to {@code facing}, across the floor. */
    static double sideways(Vector moved, Vector facing) {
        var flat = facing.clone().setY(0);
        return flat.lengthSquared() == 0 ? 0 : Math.abs(moved.getX() * flat.getZ() - moved.getZ() * flat.getX()) / flat.length();
    }

    /** Whether {@code toShooter} lies more than {@code angle} degrees off {@code facing}, at the boss's back. */
    public static boolean behind(Vector facing, Vector toShooter, double angle) {
        var flat = toShooter.clone().setY(0);
        return flat.lengthSquared() > 0 && angleTo(facing, flat) > angle;
    }

    /** Where a leap from {@code from} to {@code to} that rises {@code height} at its middle is at {@code progress} from 0 to 1. */
    public static Vector arc(Vector from, Vector to, double height, double progress) {
        return from.clone().multiply(1 - progress).add(to.clone().multiply(progress)).add(new Vector(0, 4 * height * progress * (1 - progress), 0));
    }

    /**
     * The speed across the floor that throws a player {@code distance} blocks with an upward speed of {@code lift}, so
     * they land that far away on their own floor.
     */
    public static double hurl(double distance, double lift) {
        double height = 0;
        double rise = lift;
        double reach = 0;
        double carried = 1;
        do {
            reach += carried;
            carried *= AIR_DRAG;
            height += rise;
            rise = (rise - GRAVITY) * FALL_DRAG;
        } while (height > 0);
        return distance / reach;
    }

    /** How far along a ray from {@code origin} in the unit {@code direction} it first meets a ball, if within {@code reach}. */
    public static OptionalDouble rayToBall(Vector origin, Vector direction, double reach, Vector center, double radius) {
        var toCenter = center.clone().subtract(origin);
        double along = toCenter.dot(direction);
        double missSquared = toCenter.lengthSquared() - along * along;
        if (missSquared > radius * radius) {
            return OptionalDouble.empty();
        }
        double half = Math.sqrt(radius * radius - missSquared);
        double distance = Math.max(0, along - half);
        return along + half < 0 || distance > reach ? OptionalDouble.empty() : OptionalDouble.of(distance);
    }

    static double flat(Vector a, Vector b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private static boolean level(Vector floor, Vector feet) {
        return Math.abs(feet.getY() - floor.getY()) < REACH;
    }

    static double angleTo(Vector facing, Vector toward) {
        var flat = toward.clone().setY(0);
        return flat.lengthSquared() == 0 ? 0 : Math.toDegrees(facing.clone().setY(0).angle(flat));
    }
}
