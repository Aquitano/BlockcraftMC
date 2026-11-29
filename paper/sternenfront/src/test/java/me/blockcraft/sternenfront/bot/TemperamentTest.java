package me.blockcraft.sternenfront.bot;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TemperamentTest {

    @Test
    public void aBoldBotWaitsLessAndStaysExposedLongerAndACautiousOneTheOtherWay() {
        var bold = new Temperament(1);
        var cautious = new Temperament(-1);
        assertEquals(18, bold.waiting(30, 0.4));
        assertEquals(56, bold.exposed(40, 0.4));
        assertEquals(42, cautious.waiting(30, 0.4));
        assertEquals(24, cautious.exposed(40, 0.4));
        assertEquals(30, bold.waiting(30, 0));
    }
}
