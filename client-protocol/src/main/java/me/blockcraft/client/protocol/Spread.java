package me.blockcraft.client.protocol;

/**
 * Where a bolt goes off its aim. The offset follows from a seed the server picks for each life and the shot's
 * sequence, so the client draws the bolt the server fires and cannot choose its own luck.
 */
public final class Spread {

    private static final long GOLDEN = 0x9E3779B97F4A7C15L;
    private static final double UNIT = 0x1.0p-53;

    private Spread() {
    }

    /** A unit vector in Minecraft's axes. */
    public record Direction(double x, double y, double z) {

        /** Where a look at {@code yaw} and {@code pitch} degrees points. */
        public static Direction look(float yaw, float pitch) {
            double yawRadians = Math.toRadians(yaw);
            double pitchRadians = Math.toRadians(pitch);
            double flat = Math.cos(pitchRadians);
            return new Direction(-Math.sin(yawRadians) * flat, -Math.sin(pitchRadians), Math.cos(yawRadians) * flat);
        }
    }

    /** {@code aim} moved by up to {@code size} along each axis, as the shot numbered {@code sequence} of this life is. */
    public static Direction scatter(Direction aim, long seed, int sequence, double size) {
        if (size <= 0) {
            return aim;
        }
        long state = seed + sequence * GOLDEN;
        double x = aim.x() + size * unit(state + GOLDEN);
        double y = aim.y() + size * unit(state + 2 * GOLDEN);
        double z = aim.z() + size * unit(state + 3 * GOLDEN);
        double length = Math.sqrt(x * x + y * y + z * z);
        return new Direction(x / length, y / length, z / length);
    }

    /** SplitMix64's output, spread over -1 up to 1. */
    private static double unit(long state) {
        long mixed = (state ^ (state >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        mixed ^= mixed >>> 31;
        return (mixed >>> 11) * UNIT * 2 - 1;
    }
}
