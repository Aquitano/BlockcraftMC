package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import static org.junit.Assert.*;

public class PursuitTest {

    @Test
    public void aBossThatKeepsClosingInNeverStallsButOneThatGainsNothingDoesOnceItsPatienceRunsOut() {
        var pursuit = new Pursuit(60, 0);
        for (int tick = 0; tick <= 200; tick += 5) {
            assertFalse(pursuit.stalled(tick, 40 - tick / 5.0));
        }
        assertFalse(pursuit.stalled(240, 0.5));
        assertTrue(pursuit.stalled(260, 0.5));
    }

    @Test
    public void aRestartCountsTheWholePatienceAgain() {
        var pursuit = new Pursuit(60, 0);
        pursuit.stalled(0, 11);
        assertTrue(pursuit.stalled(60, 11));
        pursuit.restart(60);
        assertFalse(pursuit.stalled(65, 11));
        assertFalse(pursuit.stalled(120, 11.5));
        assertTrue(pursuit.stalled(125, 11));
    }
}
