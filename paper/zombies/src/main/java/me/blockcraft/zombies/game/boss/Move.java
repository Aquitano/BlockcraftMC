package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.EnemyKind;
import org.bukkit.Material;

import java.util.Optional;
import java.util.Set;

/**
 * One attack of a boss. It winds up for {@code windupTicks} while its zone shows on the floor, strikes as the wind-up
 * ends, stays active for {@code activeTicks} and recovers for {@code recoverTicks}, the first {@code exposedTicks} of
 * which leave its back open. {@code damage} is a share of the boss's own damage and {@code knockback} the speed a hit
 * throws a fighter. The boss picks it by {@code weight} in {@code phases} while its target stands between
 * {@code minRange} and {@code maxRange}; a move in no phase plays only as a phase's roar.
 */
public record Move(String id, Shape shape, Clips clips, int windupTicks, int activeTicks, int recoverTicks, int exposedTicks,
                   double damage, double knockback, double weight, Set<Integer> phases, double minRange, double maxRange,
                   Optional<Hazard> hazard) {

    public Move {
        phases = Set.copyOf(phases);
    }

    /**
     * The rig's clips through the wind-up, at the strike and as the active part ends; a plain mob plays none. The
     * wind-up's clip starts {@code lead} ticks before the strike, so the moment it strikes in the clip meets the hit,
     * or as the wind-up begins with no lead.
     */
    public record Clips(Optional<String> windup, Optional<String> strike, Optional<String> end, int lead) {

        public static final Clips NONE = new Clips(Optional.empty(), Optional.empty(), Optional.empty(), 0);
    }

    /** Burning ground where the move lands, from phase {@code fromPhase} on: {@code damage} of the boss's each second. */
    public record Hazard(int fromPhase, int ticks, double radius, double damage) { }

    /** Enemies the game sends in through its windows when a roar strikes. */
    public record Adds(EnemyKind kind, int count) { }

    /** Where a move strikes, one record per kind. */
    public sealed interface Shape {

        /** A circle of {@code radius} centred {@code offset} blocks in front of the boss. */
        record Slam(double radius, double offset) implements Shape { }

        /** A cone of {@code angle} degrees either side of the facing locked at the strike, {@code range} long. */
        record Sweep(double angle, double range) implements Shape { }

        /** A run along the locked facing at {@code speed} blocks a tick, {@code width} either side; a wall stuns it for {@code stunTicks}. */
        record Charge(double speed, double width, int stunTicks) implements Shape { }

        /** A jump of {@code height} onto where the target stood at the strike, hurting within {@code radius} where it lands. */
        record Leap(double radius, double height) implements Shape { }

        /** A ring that runs along the floor out to {@code radius} over the active ticks; jumping lets it pass beneath. */
        record Shockwave(double radius) implements Shape { }

        /**
         * Seizes the nearest fighter within {@code angle} degrees and {@code range} blocks of its front and holds them for
         * the active ticks ({@code soloHoldTicks} in solo play), until teammates deal {@code freeShare} of its health.
         */
        record Grab(double angle, double range, int soloHoldTicks, double freeShare) implements Shape { }

        /** An orb of {@code item} at {@code scale} that flies at {@code speed} to the target and bursts within {@code radius}. */
        record Projectile(double speed, double radius, Material item, float scale) implements Shape { }

        /** Throws back everyone within {@code radius}, takes no damage while it lasts and may call {@code adds}. */
        record Roar(double radius, Optional<Adds> adds) implements Shape { }
    }

    /** Whether it reaches a fighter off the boss's own floor, as a leap onto them or a thrown orb does. */
    boolean reachesOffFloor() {
        return shape instanceof Shape.Leap || shape instanceof Shape.Projectile;
    }

    boolean fits(int phase, double distance) {
        return weight > 0 && phases.contains(phase) && distance >= minRange && distance <= maxRange;
    }
}
