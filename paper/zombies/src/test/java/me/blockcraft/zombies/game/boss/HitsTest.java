package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import static org.junit.Assert.*;

public class HitsTest {

    @Test
    public void aHarderDifficultyRaisesABlowOnlyUpToTheShareItMayTake() {
        double nightmare = 20 * 1.4;
        assertEquals(11, Hits.dealt(nightmare, 0.55, 0.55, 20), 1e-9);
        assertEquals(8.4, Hits.dealt(nightmare, 0.30, 0.55, 20), 1e-9);
        assertEquals(15.4, Hits.dealt(nightmare, 0.55, 0.55, 40), 1e-9);
    }
}
