package me.blockcraft.sternenfront.game;

import java.util.Optional;

/** Who won a round and what ended it. */
record RoundEnd(Optional<Faction> winner, Cause cause) {

    enum Cause { TICKETS, TIME, DESERTED }

    /** The clock ran out, though a death since the last check may already have spent a side's last reinforcement. */
    static RoundEnd atClockExpiry(Reinforcements reinforcements) {
        return new RoundEnd(reinforcements.leader(), reinforcements.exhausted() ? Cause.TICKETS : Cause.TIME);
    }

    /** The line that says what decided it: a draw at zero reinforcements is not one on time. */
    String key() {
        return "round.end." + switch (cause) {
            case TICKETS -> winner.isPresent() ? "tickets" : "draw-tickets";
            case TIME -> winner.isPresent() ? "time" : "draw-time";
            case DESERTED -> "deserted";
        };
    }
}
