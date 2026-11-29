package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;

import java.util.OptionalDouble;

/**
 * Who stands inside a move's zone. Zones lie flat on the floor at the height of their centre and reach fighters up to
 * {@link #REACH} blocks above or below it, so a fighter on a gallery over the boss stays out of a slam.
 */
public final class Geometry {

    static final double REACH = 2;
    /** How far above the floor a fighter's feet must be for a shockwave to pass beneath them. */
    static final double JUMPED = 0.4;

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

    /** On the band {@code width} either side of a ring of {@code radius}, standing on its floor rather than jumping over it. */
    public static boolean onRing(Vector center, double radius, double width, Vector feet) {
        double height = feet.getY() - center.getY();
        return height > -REACH && height < JUMPED && Math.abs(flat(center, feet) - radius) <= width;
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

    private static double angleTo(Vector facing, Vector toward) {
        var flat = toward.clone().setY(0);
        return flat.lengthSquared() == 0 ? 0 : Math.toDegrees(facing.clone().setY(0).angle(flat));
    }
}
