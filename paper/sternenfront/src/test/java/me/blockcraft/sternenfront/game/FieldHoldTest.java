package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FieldHoldTest {

    private static final RoundEnd REPUBLIC_ON_TICKETS = new RoundEnd(Optional.of(Faction.KOLONIEN), RoundEnd.Cause.TICKETS);
    private static final RoundEnd SEPARATISTS_DESERTED = new RoundEnd(Optional.of(Faction.HEGEMONIE), RoundEnd.Cause.DESERTED);
    private static final RoundEnd DRAW_ON_TIME = new RoundEnd(Optional.empty(), RoundEnd.Cause.TIME);
    private static final UUID CLONE = UUID.randomUUID();
    private static final UUID DROID = UUID.randomUUID();

    private final FieldHold hold = new FieldHold();
    private final Map<UUID, Faction> roster = new HashMap<>(Map.of(CLONE, Faction.KOLONIEN, DROID, Faction.HEGEMONIE));

    @Test
    public void theFightStopsWhenDecidedAndTheRoundClosesOnceAfterTheHold() {
        assertTrue(hold.fighting());
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, roster, 100, 60));

        var decision = new FieldHold.Decision(REPUBLIC_ON_TICKETS, List.of(CLONE));
        assertFalse(hold.fighting());
        assertEquals(new FieldHold.Holding(decision, 160), hold.stage());
        assertEquals(Optional.empty(), hold.close(159));
        assertEquals(Optional.of(decision), hold.close(160));
        assertEquals(new FieldHold.Closed(decision), hold.stage());
        assertEquals(Optional.empty(), hold.close(161));
    }

    @Test
    public void withoutAHoldTheRoundClosesInTheTickItIsDecided() {
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, roster, 100, 0));

        assertEquals(Optional.of(new FieldHold.Decision(REPUBLIC_ON_TICKETS, List.of(CLONE))), hold.close(100));
    }

    @Test
    public void aSecondEndInTheSameTickOrDuringTheHoldLeavesTheFirstStanding() {
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, roster, 100, 60));

        assertFalse(hold.decide(SEPARATISTS_DESERTED, roster, 100, 60));
        assertFalse(hold.decide(SEPARATISTS_DESERTED, roster, 130, 0));
        assertEquals(Optional.empty(), hold.close(130));
        assertEquals(REPUBLIC_ON_TICKETS, hold.close(160).orElseThrow().end());
        assertFalse(hold.decide(SEPARATISTS_DESERTED, roster, 161, 0));
    }

    @Test
    public void aWinnerWhoLeavesTheRosterDuringTheHoldStillWins() {
        assertTrue(hold.decide(REPUBLIC_ON_TICKETS, roster, 100, 60));
        roster.remove(CLONE);

        assertEquals(List.of(CLONE), hold.close(160).orElseThrow().winners());
    }

    @Test
    public void aDrawHasNoWinners() {
        assertTrue(hold.decide(DRAW_ON_TIME, roster, 100, 0));

        assertEquals(List.of(), hold.close(100).orElseThrow().winners());
    }
}
