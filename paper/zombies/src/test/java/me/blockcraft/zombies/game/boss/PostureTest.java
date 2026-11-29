package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import static org.junit.Assert.*;

public class PostureTest {

    @Test
    public void hitsWithinTheWindowBreakItsPostureAndItStartsAfresh() {
        var posture = new Posture(new Posture.Rules(0.1, 100, 50));
        assertFalse(posture.take(0, 0.04));
        assertFalse(posture.take(40, 0.04));
        assertTrue(posture.take(90, 0.03));
        assertFalse(posture.take(91, 0.05));
    }

    @Test
    public void hitsSpreadBeyondTheWindowNeverAddUp() {
        var posture = new Posture(new Posture.Rules(0.1, 100, 50));
        for (int tick = 0; tick < 1000; tick += 110) {
            assertFalse(posture.take(tick, 0.06));
        }
    }
}
