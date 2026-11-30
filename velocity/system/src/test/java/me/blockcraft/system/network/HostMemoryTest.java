package me.blockcraft.system.network;

import me.blockcraft.system.SystemConfig;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class HostMemoryTest {

    @Test
    public void aSpellIsRecordedWhenItStartsAndOnceItStayedCalm() {
        var memory = new HostMemory(new SystemConfig.Alerts.Memory(1024, 60, 1), Duration.ofMinutes(5), null, null);
        var start = Instant.parse("2026-11-29T10:00:00Z");

        assertEquals(Optional.empty(), memory.poll(4000, 0, start));
        assertEquals(Optional.of(Incidents.Kind.MEMORY_LOW), memory.poll(800, 0, start.plusSeconds(30)));
        assertEquals(Optional.empty(), memory.poll(4000, 0, start.plusSeconds(60)));
        assertEquals(Optional.empty(), memory.poll(4000, 90, start.plusSeconds(90)));
        assertEquals(Optional.empty(), memory.poll(4000, 0, start.plusSeconds(360)));
        assertEquals(Optional.of(Incidents.Kind.MEMORY_OK), memory.poll(4000, 0, start.plusSeconds(390)));
    }

    @Test
    public void swappingCountsOnlyOnceItLastsSwapPollsInARow() {
        var memory = new HostMemory(new SystemConfig.Alerts.Memory(1024, 60, 3), Duration.ofMinutes(5), null, null);
        var start = Instant.parse("2026-11-29T10:00:00Z");

        assertEquals(Optional.empty(), memory.poll(8000, 995, start));
        assertEquals(Optional.empty(), memory.poll(8000, 0, start.plusSeconds(30)));
        assertEquals(Optional.empty(), memory.poll(8000, 200, start.plusSeconds(60)));
        assertEquals(Optional.empty(), memory.poll(8000, 200, start.plusSeconds(90)));
        assertEquals(Optional.of(Incidents.Kind.MEMORY_LOW), memory.poll(8000, 200, start.plusSeconds(120)));
    }
}
