package me.blockcraft.zombies.game.boss;

import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.util.Vector;

/**
 * Draws a move's zone on the floor in dust, which every client shows without the resource pack: an outline where the
 * move reaches and a fill that grows to meet it exactly when the move strikes. A move that holds its wind-up for a
 * rolled time fills nearly full by its shortest wind-up and stays there until it strikes.
 */
final class Telegraph {

    /** How full a held wind-up's zone stays until the strike, so nobody can read the hold's end from it. */
    static final double HELD = 0.9;
    private static final double SPACING = 0.45;
    /** A large zone spaces its points wider instead of sending more packets. */
    private static final int MAX_POINTS = 64;
    private static final double LIFT = 0.15;

    private final Particle.DustOptions outline;
    private final Particle.DustOptions fill;

    Telegraph(BossSpec.Style style) {
        outline = new Particle.DustOptions(style.outline(), 1.3f);
        fill = new Particle.DustOptions(style.fill(), 1.1f);
    }

    /** How full the zone is {@code elapsed} ticks into a wind-up of {@code windup} ticks whose shortest roll was {@code shortest}. */
    static double fill(int elapsed, int shortest, int windup) {
        if (elapsed >= windup) {
            return 1;
        }
        double grown = Math.min(1, elapsed / (double) Math.max(1, shortest));
        return windup > shortest ? grown * HELD : grown;
    }

    void circle(World world, Vector center, double radius, double progress) {
        ring(world, center, radius, outline);
        if (progress > 0) {
            ring(world, center, radius * progress, fill);
        }
    }

    void ring(World world, Vector center, double radius) {
        ring(world, center, radius, outline);
    }

    /** The inner ring of a shockwave's wind-up, which closes in on the boss until the stomp. */
    void closing(World world, Vector center, double radius) {
        ring(world, center, radius, fill);
    }

    /** A flare's band from {@code inner} out to {@code outer}, filling outwards; inside {@code inner} is safe. */
    void band(World world, Vector center, double inner, double outer, double progress) {
        ring(world, center, inner, outline);
        ring(world, center, outer, outline);
        if (progress > 0) {
            ring(world, center, inner + (outer - inner) * progress, fill);
        }
    }

    void cone(World world, Vector apex, Vector facing, double angle, double range, double progress) {
        double yaw = Math.atan2(-facing.getX(), facing.getZ());
        double half = Math.toRadians(angle);
        line(world, apex, direction(yaw - half), range, outline);
        line(world, apex, direction(yaw + half), range, outline);
        arc(world, apex, yaw, half, range, outline);
        if (progress > 0) {
            arc(world, apex, yaw, half, range * progress, fill);
        }
    }

    void lane(World world, Vector start, Vector direction, double length, double width, double progress) {
        var side = new Vector(direction.getZ(), 0, -direction.getX()).multiply(width);
        line(world, start.clone().add(side), direction, length, outline);
        line(world, start.clone().subtract(side), direction, length, outline);
        var end = start.clone().add(direction.clone().multiply(length));
        line(world, end.clone().subtract(side), side.clone().normalize(), width * 2, outline);
        if (progress > 0) {
            line(world, start, direction, length * progress, fill);
        }
    }

    private void ring(World world, Vector center, double radius, Particle.DustOptions dust) {
        int points = Math.clamp((int) Math.ceil(2 * Math.PI * radius / SPACING), 6, MAX_POINTS);
        for (int point = 0; point < points; point++) {
            double angle = 2 * Math.PI * point / points;
            world.spawnParticle(Particle.DUST, center.getX() + Math.cos(angle) * radius, center.getY() + LIFT,
                    center.getZ() + Math.sin(angle) * radius, 1, 0, 0, 0, dust);
        }
    }

    private void arc(World world, Vector apex, double yaw, double half, double radius, Particle.DustOptions dust) {
        int points = Math.clamp((int) Math.ceil(2 * half * radius / SPACING), 3, MAX_POINTS);
        for (int point = 0; point <= points; point++) {
            var toward = direction(yaw - half + 2 * half * point / points);
            world.spawnParticle(Particle.DUST, apex.getX() + toward.getX() * radius, apex.getY() + LIFT,
                    apex.getZ() + toward.getZ() * radius, 1, 0, 0, 0, dust);
        }
    }

    private void line(World world, Vector from, Vector direction, double length, Particle.DustOptions dust) {
        int points = Math.clamp((int) Math.ceil(length / SPACING), 1, MAX_POINTS);
        for (int point = 0; point <= points; point++) {
            double along = length * point / points;
            world.spawnParticle(Particle.DUST, from.getX() + direction.getX() * along, from.getY() + LIFT,
                    from.getZ() + direction.getZ() * along, 1, 0, 0, 0, dust);
        }
    }

    private static Vector direction(double yaw) {
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }
}
