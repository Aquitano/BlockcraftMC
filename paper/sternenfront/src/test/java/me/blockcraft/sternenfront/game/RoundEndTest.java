package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class RoundEndTest {

    @Test
    public void theEndNamesWhatDecidedItAndADrawAtZeroIsNotOneOnTime() {
        var republic = Optional.of(Faction.KOLONIEN);

        assertEquals("round.end.tickets", new RoundEnd(republic, RoundEnd.Cause.TICKETS).key());
        assertEquals("round.end.time", new RoundEnd(republic, RoundEnd.Cause.TIME).key());
        assertEquals("round.end.deserted", new RoundEnd(republic, RoundEnd.Cause.DESERTED).key());
        assertEquals("round.end.draw-tickets", new RoundEnd(Optional.empty(), RoundEnd.Cause.TICKETS).key());
        assertEquals("round.end.draw-time", new RoundEnd(Optional.empty(), RoundEnd.Cause.TIME).key());
        assertEquals("round.end.abandoned", new RoundEnd(Optional.empty(), RoundEnd.Cause.ABANDONED).key());
    }

    @Test
    public void theHeldFieldNamesTheWinnerOrADrawAndWhatDecidedIt() {
        var won = new RoundEnd(Optional.of(Faction.KOLONIEN), RoundEnd.Cause.DESERTED);
        var drawn = new RoundEnd(Optional.empty(), RoundEnd.Cause.TIME);

        assertEquals("round.hold.win", won.holdTitleKey());
        assertEquals("round.hold.reason.deserted", won.holdReasonKey());
        assertEquals("round.hold.draw", drawn.holdTitleKey());
        assertEquals("round.hold.reason.draw-time", drawn.holdReasonKey());
    }

    @Test
    public void aClockThatRunsOutAfterTheLastReinforcementWasSpentReportsTheTickets() {
        var reinforcements = new Reinforcements(10);
        reinforcements.lose(Faction.HEGEMONIE, 10);

        var end = RoundEnd.atClockExpiry(reinforcements);

        assertEquals(Optional.of(Faction.KOLONIEN), end.winner());
        assertEquals("round.end.tickets", end.key());
    }
}
