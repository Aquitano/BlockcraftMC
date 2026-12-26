package me.blockcraft.sternenfront.bot;

import me.blockcraft.api.scenery.FurnitureSolids;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

final class BotCover {

    // Paper can complete a skeleton's final path node 0.45 blocks away on each horizontal axis.
    private static final double PEEK_CLEARANCE = 0.5;
    /** Past the 0.64 blocks a path can end off its final node on a diagonal, so a bot stopped there has arrived. */
    private static final double ARRIVAL_REACH = 0.7;
    private static final double SUPPRESSED_SHARE = 0.6;

    private BotCover() { }

    static boolean arrived(Location feet, Location eye, Location destination, Location threat, boolean peeking) {
        return feet.distanceSquared(destination) <= ARRIVAL_REACH * ARRIVAL_REACH && (peeking
                ? !blocked(eye, threat) : shields(feet, eye.getY() - feet.getY(), threat));
    }

    static boolean shields(Location feet, double eyeHeight, Location threat) {
        return blocked(threat, feet.clone().add(0, eyeHeight, 0))
                && blocked(threat, feet.clone().add(0, 0.9, 0));
    }

    static boolean clearPeek(Location feet, double eyeHeight, Location threat) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (blocked(feet.clone().add(dx * PEEK_CLEARANCE, eyeHeight, dz * PEEK_CLEARANCE), threat)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether a bolt toward {@code threat} flies most of the way there, so it hits the enemy's cover rather than ours. */
    static boolean suppressible(Location eye, Location threat) {
        var direction = threat.toVector().subtract(eye.toVector());
        double distance = direction.length();
        if (distance < 0.01) {
            return false;
        }
        var hit = FurnitureSolids.rayTrace(eye, direction.normalize(), distance);
        return hit == null || hit.getHitPosition().distance(eye.toVector()) >= distance * SUPPRESSED_SHARE;
    }

    static boolean blocked(Location from, Location to) {
        var direction = to.toVector().subtract(from.toVector());
        double distance = direction.length();
        return distance > 0.01 && FurnitureSolids.rayTrace(from, direction.normalize(), distance) != null;
    }

    static Optional<Location> find(Mob mob, Location around, List<Location> preferred, double radius,
                                   Predicate<Location> suitable) {
        mob.getPathfinder().stopPathfinding();
        var candidates = new ArrayList<>(preferred);
        candidates.add(around);
        for (double distance = 2; distance <= radius; distance += 2) {
            for (int direction = 0; direction < 8; direction++) {
                double angle = direction * Math.PI / 4;
                var at = around.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
                at.setX(at.getBlockX() + 0.5);
                at.setZ(at.getBlockZ() + 0.5);
                candidates.add(at);
            }
        }
        var here = mob.getLocation();
        return candidates.stream().filter(at -> around.distanceSquared(at) <= radius * radius)
                .filter(BotCover::standingSpace)
                .filter(suitable)
                .sorted(Comparator.comparingDouble(here::distanceSquared))
                .filter(at -> {
                    var path = mob.getPathfinder().findPath(at);
                    return path != null && path.canReachFinalPoint();
                }).findFirst();
    }

    static boolean standingSpace(Location feet) {
        return feet.getBlock().isPassable() && feet.clone().add(0, 1, 0).getBlock().isPassable()
                && feet.clone().subtract(0, 0.1, 0).getBlock().getType().isSolid();
    }
}
