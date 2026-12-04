package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.Assert.*;

public class FollowUpTest {

    private static final FollowUp LUNGE = new FollowUp("lunge", new FollowUp.When.Dodged(), new Span(4, 8), 1);
    private static final FollowUp POUND = new FollowUp("pound", new FollowUp.When.Near(4), new Span(4, 12), 1);
    private static final FollowUp CHARGE = new FollowUp("charge", new FollowUp.When.Far(4), Span.ZERO, 1);
    private static final List<FollowUp> DOUBLE = List.of(LUNGE, POUND, CHARGE);

    @Test
    public void theFirstFollowUpWhoseConditionHoldsPlays() {
        assertEquals(Optional.of(LUNGE), FollowUp.first(DOUBLE, moment(3, 0, true, false), () -> 0));
        assertEquals(Optional.of(POUND), FollowUp.first(DOUBLE, moment(3, 0, false, false), () -> 0));
        assertEquals(Optional.of(CHARGE), FollowUp.first(DOUBLE, moment(6, 0, false, false), () -> 0));
        var behind = new FollowUp("backhand", new FollowUp.When.Behind(110), Span.ZERO, 1);
        var toss = new FollowUp("toss", new FollowUp.When.Holding(), Span.ZERO, 1);
        assertEquals(Optional.of(behind), FollowUp.first(List.of(toss, behind), moment(2, 150, false, false), () -> 0));
        assertEquals(Optional.of(toss), FollowUp.first(List.of(toss, behind), moment(2, 150, false, true), () -> 0));
        assertTrue(FollowUp.first(List.of(toss, behind), moment(2, 90, false, false), () -> 0).isEmpty());
    }

    @Test
    public void aFollowUpWithAChanceLetsTheNextOneTryWhenItsRollFails() {
        var maybe = new FollowUp("triple", new FollowUp.When.Always(), Span.ZERO, 0.3);
        var always = new FollowUp("roar", new FollowUp.When.Always(), Span.ZERO, 1);
        assertEquals(Optional.of(maybe), FollowUp.first(List.of(maybe, always), moment(1, 0, false, false), () -> 0.29));
        assertEquals(Optional.of(always), FollowUp.first(List.of(maybe, always), moment(1, 0, false, false), () -> 0.3));
    }

    private static FollowUp.Moment moment(double distance, double offFacing, boolean dodged, boolean holding) {
        return new FollowUp.Moment(distance, offFacing, dodged, holding);
    }
}
