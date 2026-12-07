package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FieldHoldTest {

    private static final RoundEnd REPUBLIC_ON_TICKETS = new RoundEnd(Optional.of(Faction.KOLONIEN), RoundEnd.Cause.TICKETS);
    private static final RoundEnd SEPARATISTS_DESERTED = new RoundEnd(Optional.of(Faction.HEGEMONIE), RoundEnd.Cause.DESERTED);

    private final FieldHold hold = new FieldHold();

    @Test
    public void theFightStopsWhenDecidedAndTheRoundClosesOnceAfterTheHold() {
        assertTrue(hold.fighting());
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, 100, 60));

        assertFalse(hold.fighting());
        assertEquals(new FieldHold.Holding(REPUBLIC_ON_TICKETS, 160), hold.stage());
        assertEquals(Optional.empty(), hold.close(159));
        assertEquals(Optional.of(REPUBLIC_ON_TICKETS), hold.close(160));
        assertEquals(new FieldHold.Closed(REPUBLIC_ON_TICKETS), hold.stage());
        assertEquals(Optional.empty(), hold.close(161));
    }

    @Test
    public void withoutAHoldTheRoundClosesInTheTickItIsDecided() {
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, 100, 0));

        assertEquals(Optional.of(REPUBLIC_ON_TICKETS), hold.close(100));
    }

    @Test
    public void aSecondEndInTheSameTickOrDuringTheHoldLeavesTheFirstStanding() {
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, 100, 60));

        assertFalse(hold.decide(SEPARATISTS_DESERTED, 100, 60));
        assertFalse(hold.decide(SEPARATISTS_DESERTED, 130, 0));
        assertEquals(Optional.empty(), hold.close(130));
        assertEquals(Optional.of(REPUBLIC_ON_TICKETS), hold.close(160));
        assertFalse(hold.decide(SEPARATISTS_DESERTED, 161, 0));
    }
}
