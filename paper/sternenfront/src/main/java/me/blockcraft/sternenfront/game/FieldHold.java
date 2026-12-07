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

    /** A player's name as others see it, and the real one their coins are booked under. */
    record Names(String shown, String real) { }

    record Honour(RoundTally.Award award, Names winner) { }

    /**
     * The end, who wins it and the battle awards, as the round stood in the tick it was decided; leaving during the hold
     * changes none of them. An award counts only for a winner who was there to receive it, as at a close without a hold.
     */
    record Decision(RoundEnd end, List<UUID> winners, List<Honour> honours) {

        static Decision of(RoundEnd end, Map<UUID, Faction> roster, List<RoundTally.Award> awards, Map<UUID, Names> present) {
            var winners = end.winner().map(faction -> roster.entrySet().stream()
                    .filter(entry -> entry.getValue() == faction).map(Map.Entry::getKey).toList()).orElse(List.of());
            var honours = awards.stream().filter(award -> present.containsKey(award.winner()))
                    .map(award -> new Honour(award, present.get(award.winner()))).toList();
            return new Decision(end, winners, honours);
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
    boolean decide(Decision decision, long tick, int holdTicks) {
        if (!fighting()) {
            return false;
        }
        stage = new Holding(decision, tick + Math.max(0, holdTicks));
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
