package me.blockcraft.sternenfront.game;

import java.util.Optional;

/**
 * How a round ends: the fight stops in the tick it is decided, the field holds that result for a beat, then the round
 * closes. The first end decided is the one that stands; a second one, in the same tick or during the hold, changes
 * nothing.
 */
final class FieldHold {

    sealed interface Stage permits Fighting, Holding, Closed { }

    record Fighting() implements Stage { }

    record Holding(RoundEnd end, long closesAt) implements Stage { }

    record Closed(RoundEnd end) implements Stage { }

    private Stage stage = new Fighting();

    Stage stage() {
        return stage;
    }

    boolean fighting() {
        return stage instanceof Fighting;
    }

    /** Decides the round at {@code tick}, to close {@code holdTicks} later; false if an end was decided already. */
    boolean decide(RoundEnd end, long tick, int holdTicks) {
        if (!fighting()) {
            return false;
        }
        stage = new Holding(end, tick + Math.max(0, holdTicks));
        return true;
    }

    /** The decided end once its hold is over at {@code tick}, and only once. */
    Optional<RoundEnd> close(long tick) {
        if (stage instanceof Holding(var end, var closesAt) && tick >= closesAt) {
            stage = new Closed(end);
            return Optional.of(end);
        }
        return Optional.empty();
    }
}
