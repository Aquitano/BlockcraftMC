package me.blockcraft.client.protocol;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class SpreadTest {

    private static final Spread.Direction AHEAD = Spread.Direction.look(30, -10);

    @Test
    public void theSameSeedAndSequenceScatterTheSameWay() {
        assertEquals(Spread.scatter(AHEAD, 42, 7, 0.05), Spread.scatter(AHEAD, 42, 7, 0.05));
        assertNotEquals(Spread.scatter(AHEAD, 42, 7, 0.05), Spread.scatter(AHEAD, 42, 8, 0.05));
        assertNotEquals(Spread.scatter(AHEAD, 42, 7, 0.05), Spread.scatter(AHEAD, 43, 7, 0.05));
    }

    @Test
    public void aShotStaysWithinItsSpreadAndAColdSteadyOneGoesStraight() {
        assertEquals(AHEAD, Spread.scatter(AHEAD, 42, 7, 0));
        for (int sequence = 0; sequence < 1000; sequence++) {
            var shot = Spread.scatter(AHEAD, 42, sequence, 0.05);
            double off = Math.acos(shot.x() * AHEAD.x() + shot.y() * AHEAD.y() + shot.z() * AHEAD.z());
            assertTrue(off <= Math.asin(0.05 * Math.sqrt(3)) + 1e-9);
        }
    }
}
