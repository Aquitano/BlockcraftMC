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

    private FieldHold.Decision decided(RoundEnd end) {
        return FieldHold.Decision.of(end, roster, List.of(), Map.of());
    }

    @Test
    public void theFightStopsWhenDecidedAndTheRoundClosesOnceAfterTheHold() {
        assertTrue(hold.fighting());
        assertTrue(hold.decide(decided(REPUBLIC_ON_TICKETS), 100, 60));

        var decision = new FieldHold.Decision(REPUBLIC_ON_TICKETS, List.of(CLONE), List.of());
        assertFalse(hold.fighting());
        assertEquals(new FieldHold.Holding(decision, 160), hold.stage());
        assertEquals(Optional.empty(), hold.close(159));
        assertEquals(Optional.of(decision), hold.close(160));
        assertEquals(new FieldHold.Closed(decision), hold.stage());
        assertEquals(Optional.empty(), hold.close(161));
    }

    @Test
    public void withoutAHoldTheRoundClosesInTheTickItIsDecided() {
        assertTrue(hold.decide(decided(REPUBLIC_ON_TICKETS), 100, 0));

        assertEquals(Optional.of(new FieldHold.Decision(REPUBLIC_ON_TICKETS, List.of(CLONE), List.of())), hold.close(100));
    }

    @Test
    public void aSecondEndInTheSameTickOrDuringTheHoldLeavesTheFirstStanding() {
        assertTrue(hold.decide(decided(REPUBLIC_ON_TICKETS), 100, 60));

        assertFalse(hold.decide(decided(SEPARATISTS_DESERTED), 100, 60));
        assertFalse(hold.decide(decided(SEPARATISTS_DESERTED), 130, 0));
        assertEquals(Optional.empty(), hold.close(130));
        assertEquals(REPUBLIC_ON_TICKETS, hold.close(160).orElseThrow().end());
        assertFalse(hold.decide(decided(SEPARATISTS_DESERTED), 161, 0));
    }

    @Test
    public void aWinnerWhoLeavesTheRosterDuringTheHoldStillWins() {
        assertTrue(hold.decide(decided(REPUBLIC_ON_TICKETS), 100, 60));
        roster.remove(CLONE);

        assertEquals(List.of(CLONE), hold.close(160).orElseThrow().winners());
    }

    @Test
    public void aBattleAwardStaysWithAWinnerWhoWasThereAtTheDecisionAndPassesOverOneWhoWasAway() {
        var mvp = new RoundTally.Award("mvp", CLONE, 40);
        var sharpshooter = new RoundTally.Award("sharpshooter", DROID, 3);
        var clone = new FieldHold.Names("Blitz", "Mara");

        var decision = FieldHold.Decision.of(REPUBLIC_ON_TICKETS, roster, List.of(mvp, sharpshooter), Map.of(CLONE, clone));

        assertEquals(List.of(new FieldHold.Honour(mvp, clone)), decision.honours());
    }

    @Test
    public void aDrawHasNoWinners() {
        assertTrue(hold.decide(decided(DRAW_ON_TIME), 100, 0));

        assertEquals(List.of(), hold.close(100).orElseThrow().winners());
    }
}
