package me.blockcraft.core.staff;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class FlagBurstsTest {

    @Test
    public void aCheckIsReportedOncePerWindowWhileEnoughDistinctPlayersFlagIt() {
        var bursts = new FlagBursts(3, Duration.ofMinutes(10));
        var start = Instant.parse("2026-11-29T20:00:00Z");
        var repeat = UUID.randomUUID();

        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", UUID.randomUUID(), start));
        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", repeat, start.plusSeconds(601)));
        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", repeat, start.plusSeconds(602)));
        assertEquals(OptionalInt.empty(), bursts.flag("Reach", UUID.randomUUID(), start.plusSeconds(603)));
        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", UUID.randomUUID(), start.plusSeconds(604)));
        assertEquals(OptionalInt.of(3), bursts.flag("TimerLimit", UUID.randomUUID(), start.plusSeconds(605)));
        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", UUID.randomUUID(), start.plusSeconds(606)));
        assertEquals(OptionalInt.empty(), bursts.flag("TimerLimit", repeat, start.plusSeconds(900)));
        assertEquals(OptionalInt.of(3), bursts.flag("TimerLimit", UUID.randomUUID(), start.plusSeconds(1206)));
    }
}
