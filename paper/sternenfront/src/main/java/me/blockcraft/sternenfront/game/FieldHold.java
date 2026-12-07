package me.blockcraft.sternenfront.game;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How a round ends: the fight stops in the tick it is decided, the field holds that result for a beat, then the round
 * closes. The first end decided is the one that stands; a second one, in the same tick or during the hold, changes
 * nothing.
 */
final class FieldHold {

    sealed interface Stage permits Fighting, Holding, Closed { }

    record Fighting() implements Stage { }

    record Holding(Decision decision, long closesAt) implements Stage { }

    record Closed(Decision decision) implements Stage { }

    /** The end and who wins it, as the roster stood in the tick it was decided; leaving during the hold changes neither. */
    record Decision(RoundEnd end, List<UUID> winners) {

        static Decision of(RoundEnd end, Map<UUID, Faction> roster) {
            return new Decision(end, end.winner().map(faction -> roster.entrySet().stream()
                    .filter(entry -> entry.getValue() == faction).map(Map.Entry::getKey).toList()).orElse(List.of()));
        }
    }

    private Stage stage = new Fighting();

    Stage stage() {
        return stage;
    }

    boolean fighting() {
        return stage instanceof Fighting;
    }

    /** Decides the round at {@code tick}, to close {@code holdTicks} later; false if an end was decided already. */
    boolean decide(RoundEnd end, Map<UUID, Faction> roster, long tick, int holdTicks) {
        if (!fighting()) {
            return false;
        }
        stage = new Holding(Decision.of(end, roster), tick + Math.max(0, holdTicks));
        return true;
    }

    /** The decision once its hold is over at {@code tick}, and only once. */
    Optional<Decision> close(long tick) {
        if (stage instanceof Holding(var decision, var closesAt) && tick >= closesAt) {
            stage = new Closed(decision);
            return Optional.of(decision);
        }
        return Optional.empty();
    }
}
