package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.EnemyKind;
import org.bukkit.Material;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One attack of a boss. It winds up while its zone shows on the floor and it turns after its target, strikes as the
 * wind-up ends, stays active, and recovers with its back open for part of that. Its follow-ups string it into the next
 * move with no recovery between. {@code damage} is a share of the boss's damage, {@code knockback} the speed a hit
 * throws a fighter, {@code sound} rises through its wind-up, and an {@code invulnerable} move takes no damage from its
 * wind-up to the end of its recovery.
 */
public record Move(String id, Shape shape, Clips clips, Timing timing, Aim aim, Pick pick, double damage, double knockback,
                   Optional<String> sound, boolean invulnerable, Optional<Hazard> hazard, List<FollowUp> followUps,
                   Optional<Feint> feint) {

    /** How much of the way to its target a charge needs clear, so it never runs into cover just short of them. */
    private static final double CLEAR_RUN = 0.7;

    public Move {
        followUps = List.copyOf(followUps);
    }

    /**
     * It winds up for {@code windup} ticks, rolled anew each time, stays active for {@code activeTicks} and recovers for
     * {@code recoverTicks}, the first {@code exposedTicks} of which leave its back open.
     */
    public record Timing(Span windup, int activeTicks, int recoverTicks, int exposedTicks) { }

    /**
     * Through its wind-up it turns at most {@code turn} degrees a tick towards where its target will stand
     * {@code leadTicks} later, until {@code lockTicks} before the strike; while active it turns {@code activeTurn}.
     */
    public record Aim(double turn, int lockTicks, double activeTurn, int leadTicks) { }

    /**
     * The boss picks it by {@code weight} in {@code phases} while its target stands between {@code minRange} and
     * {@code maxRange}, no sooner than {@code cooldownTicks} after the last time, and with {@code afterDodgeTicks} only
     * that long after its target dodged. A move in no phase plays only as a follow-up or a phase's roar.
     */
    public record Pick(double weight, Set<Integer> phases, double minRange, double maxRange, int cooldownTicks,
                       int afterDodgeTicks) {

        public Pick {
            phases = Set.copyOf(phases);
        }

        boolean fits(int phase, double distance) {
            return weight > 0 && phases.contains(phase) && distance >= minRange && distance <= maxRange;
        }
    }

    /**
     * The rig's clips. {@code windup} starts {@code lead} ticks before the strike so its key moment meets the hit, and
     * plays faster when the wind-up is shorter than that; {@code hold} loops from the wind-up's start until then, easing
     * in over {@code holdLerp} ticks, and {@code active} loops through the active part. A plain mob plays none.
     */
    public record Clips(Optional<String> windup, int lead, Optional<String> hold, int holdLerp, Optional<String> active) {

        public static final Clips NONE = new Clips(Optional.empty(), 0, Optional.empty(), 0, Optional.empty());
    }

    /** {@code atTicks} into its wind-up it becomes {@code into}, which winds up from there with its own zone and clip. */
    public record Feint(String into, int atTicks) { }

    /** Burning ground where the move lands, from phase {@code fromPhase} on: {@code damage} of the boss's each second. */
    public record Hazard(int fromPhase, int ticks, double radius, double damage) { }

    /** Where a move strikes, one record per kind. */
    public sealed interface Shape {

        /** A circle of {@code radius} centred {@code offset} blocks in front of the boss. */
        record Slam(double radius, double offset) implements Shape { }

        /**
         * A blade that crosses {@code angle} degrees either side of its facing, from its left to its right, over the active
         * ticks and {@code range} long. With a {@code clearance}, a fighter whose feet are that high off the floor as it
         * passes jumps it.
         */
        record Sweep(double angle, double range, double clearance) implements Shape { }

        /** A run along the locked facing at {@code speed} blocks a tick, {@code width} either side; a wall stuns it for {@code stunTicks}. */
        record Charge(double speed, double width, int stunTicks) implements Shape { }

        /** A jump of {@code height} onto where the target will stand, hurting within {@code radius} where it lands. */
        record Leap(double radius, double height) implements Shape { }

        /**
         * A ring that runs along the floor out to {@code radius} over the active ticks; jumping lets it pass beneath.
         * With a {@code roar} the boss roars it as the wind-up begins, and cracks run out across the floor to the radius.
         */
        record Shockwave(double radius, Optional<String> roar) implements Shape { }

        /**
         * A lunge of {@code lunge} blocks over the active ticks that seizes the nearest fighter within {@code angle}
         * degrees and {@code range} of its front, then holds them for {@code holdTicks} ({@code soloHoldTicks} in solo
         * play), hurting {@code holdDamage} each second, until teammates deal {@code freeShare} of its health.
         */
        record Grab(double angle, double range, double lunge, int holdTicks, int soloHoldTicks, double freeShare,
                    double holdDamage) implements Shape { }

        /** Hurls the fighter in its grip {@code distance} blocks ahead; the move's damage lands as they do. */
        record Toss(double distance) implements Shape { }

        /**
         * An orb of {@code item} at {@code scale} that flies at {@code speed} blocks a tick to where its target will stand,
         * lobbed {@code arc} blocks high, and bursts within {@code radius}. A shot pops it.
         */
        record Projectile(double speed, double radius, Material item, float scale, double arc) implements Shape { }

        /** Throws back everyone within {@code radius}, calls {@code adds} and gives every fighter {@code heal} of their health. */
        record Roar(double radius, Map<EnemyKind, Integer> adds, double heal) implements Shape {

            public Roar {
                adds = Map.copyOf(adds);
            }
        }

        /** A blaze that reaches everyone within {@code radius}, at any height, but those within {@code safe} of it. */
        record Flare(double radius, double safe) implements Shape { }

        /**
         * Rubble that falls over the active ticks onto every fighter in its room who stands off its floor or beyond
         * {@code beyond}, sight or not: {@code pieces} of it, each hurting within {@code radius}, around where they stood
         * at the strike and {@code spread} from it, so one step aside does not clear it.
         */
        record Debris(double radius, double beyond, int pieces, double spread) implements Shape { }
    }

    /**
     * Whether it may go for a target {@code distance} away with {@code lane} blocks clear towards them: always, but a charge
     * only with its min-range and most of the way clear, as one into cover would stun itself for free.
     */
    boolean runs(double lane, double distance) {
        return !(shape instanceof Shape.Charge) || lane >= Math.max(pick.minRange(), CLEAR_RUN * distance);
    }

    /** Whether it reaches a fighter off the boss's own floor, such as on a gallery above it. */
    boolean reachesOffFloor() {
        return shape instanceof Shape.Leap || shape instanceof Shape.Projectile || shape instanceof Shape.Debris
                || shape instanceof Shape.Flare;
    }
}
