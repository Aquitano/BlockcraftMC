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
    }
}
