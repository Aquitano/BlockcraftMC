package me.blockcraft.sternenfront.bot;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CoverCycleTest {

    @Test
    public void ducksForItsWaitThenPeeksForItsExposureAndDucksBack() {
        var cycle = new CoverCycle();
        assertEquals(CoverCycle.Turn.STAY, cycle.update(true, 100, 10));
        assertEquals(CoverCycle.Turn.STAY, cycle.update(true, 109, 10));
        assertEquals(CoverCycle.Turn.PEEK, cycle.update(true, 110, 10));
        cycle.peek(true);
        assertTrue(cycle.peeking());
        assertEquals(CoverCycle.Turn.STAY, cycle.update(true, 120, 14));
        assertEquals(CoverCycle.Turn.STAY, cycle.update(true, 133, 14));
        assertEquals(CoverCycle.Turn.DUCK, cycle.update(true, 134, 14));
        assertFalse(cycle.peeking());
    }

    @Test
    public void theWalkBetweenCoverAndPeekCostsNoTimeOutOrBehind() {
        var cycle = new CoverCycle();
        assertEquals(CoverCycle.Turn.STAY, cycle.update(false, 100, 10));
        assertEquals(CoverCycle.Turn.STAY, cycle.update(false, 200, 10));
        assertTrue(cycle.underway());
        assertEquals(CoverCycle.Turn.STAY, cycle.update(true, 204, 10));
        assertFalse(cycle.underway());
        assertFalse(cycle.due(213));
        assertTrue(cycle.due(214));
    }

    @Test
    public void onlyTheStepBackFromAPeekCountsAsDucking() {
        var cycle = new CoverCycle();
        assertFalse(cycle.ducking());
        cycle.update(true, 0, 10);
        cycle.update(true, 10, 10);
        cycle.peek(true);
        assertFalse(cycle.ducking());
        cycle.update(true, 20, 14);
        assertEquals(CoverCycle.Turn.DUCK, cycle.update(true, 34, 14));
        assertTrue(cycle.ducking());
        cycle.update(false, 38, 10);
        assertTrue(cycle.ducking());
        cycle.update(true, 42, 10);
        assertFalse(cycle.ducking());
    }

    @Test
    public void aPeekThatFoundNoSpotLeavesTheBotBehindItsCover() {
        var cycle = new CoverCycle();
        cycle.update(true, 0, 10);
        assertEquals(CoverCycle.Turn.PEEK, cycle.update(true, 10, 10));
        cycle.peek(false);
        assertFalse(cycle.peeking());
        assertTrue(cycle.underway());
    }
}
