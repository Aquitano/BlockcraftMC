package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.*;

public class TelegraphTest {

    @Test
    public void aFixedWindUpFillsItsZoneJustAsItStrikes() {
        assertEquals(0, Telegraph.fill(0, 20, 20), 1e-9);
        assertEquals(0.5, Telegraph.fill(10, 20, 20), 1e-9);
        assertEquals(1, Telegraph.fill(20, 20, 20), 1e-9);
    }

    @Test
    public void aHeldWindUpRollsWithinItsSpanAndHoldsNearlyFullUntilItSnapsAtTheStrike() {
        var hold = Span.parse("20to44").orElseThrow();
        assertEquals(20, hold.roll(0));
        assertEquals(44, hold.roll(0.999));
        assertEquals(new Span(17, 37), hold.times(0.85));
        assertEquals(Optional.of(new Span(12, 12)), Span.parse("12"));
        assertTrue(Span.parse("40to20").isEmpty());
        assertTrue(Span.parse("soon").isEmpty());
        assertEquals(Telegraph.HELD / 2, Telegraph.fill(10, 20, 40), 1e-9);
        assertEquals(Telegraph.HELD, Telegraph.fill(20, 20, 40), 1e-9);
        assertEquals(Telegraph.HELD, Telegraph.fill(39, 20, 40), 1e-9);
        assertEquals(1, Telegraph.fill(40, 20, 40), 1e-9);
    }
}
