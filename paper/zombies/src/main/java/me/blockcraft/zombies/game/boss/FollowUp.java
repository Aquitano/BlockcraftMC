package me.blockcraft.zombies.game.boss;

import java.util.List;
import java.util.Optional;
import java.util.function.DoubleSupplier;

/**
 * A link that may follow a move in a string. As the move's active part ends, the first of its follow-ups whose
 * condition holds and whose {@code chance} comes up plays {@code move} after {@code delay}, with no recovery between.
 */
public record FollowUp(String move, When when, Span delay, double chance) {

    /** How the fight stood as a link's active part ended. */
    public record Moment(double distance, double offFacing, boolean dodged, boolean holding) { }

    /** What must hold for a follow-up to play. */
    public sealed interface When {

        boolean holds(Moment moment);

        record Always() implements When {
            @Override
            public boolean holds(Moment moment) {
                return true;
            }
        }

        /** The target stands within {@code blocks}. */
        record Near(double blocks) implements When {
            @Override
            public boolean holds(Moment moment) {
                return moment.distance() <= blocks;
            }
        }

        record Far(double blocks) implements When {
            @Override
            public boolean holds(Moment moment) {
                return moment.distance() > blocks;
            }
        }

        /** The target stands more than {@code degrees} off the boss's facing. */
        record Behind(double degrees) implements When {
            @Override
            public boolean holds(Moment moment) {
                return moment.offFacing() > degrees;
            }
        }

        /** The target moved away from where it stood as the link's wind-up began. */
        record Dodged() implements When {
            @Override
            public boolean holds(Moment moment) {
                return moment.dodged();
            }
        }

        /** The boss still has a fighter in its grip whom a teammate could free; it never carries a lone fighter on. */
        record Holding() implements When {
            @Override
            public boolean holds(Moment moment) {
                return moment.holding();
            }
        }
    }

    /** The first follow-up that plays at {@code moment}; {@code rolls} gives each one with a chance below 1 its own roll. */
    public static Optional<FollowUp> first(List<FollowUp> followUps, Moment moment, DoubleSupplier rolls) {
        for (var followUp : followUps) {
            if (followUp.when().holds(moment) && (followUp.chance() >= 1 || rolls.getAsDouble() < followUp.chance())) {
                return Optional.of(followUp);
            }
        }
        return Optional.empty();
    }
}
