package me.blockcraft.system.network;

import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LagWatchTest {

    @Test
    public void lagCountsOnlyOnceTheServerStayedSlowLongEnough() {
        var watch = new LagWatch(50, Duration.ofSeconds(25));
        var start = Instant.parse("2026-12-06T20:00:00Z");

        assertTrue(watch.poll(List.of(server(80)), start).isEmpty());
        assertTrue(watch.poll(List.of(server(80)), start.plusSeconds(10)).isEmpty());
        assertTrue(watch.poll(List.of(server(20)), start.plusSeconds(15)).isEmpty());
        assertTrue(watch.poll(List.of(server(80)), start.plusSeconds(20)).isEmpty());
        assertTrue(watch.poll(List.of(server(80)), start.plusSeconds(40)).isEmpty());
        assertEquals(List.of(new LagWatch.Change(server(80), true)), watch.poll(List.of(server(80)), start.plusSeconds(45)));
    }

    @Test
    public void manyReadsOfOneSlowHeartbeatAreNotLag() {
        var watch = new LagWatch(50, Duration.ofSeconds(25));
        var start = Instant.parse("2026-12-06T20:00:00Z");

        for (int read = 0; read < 10; read++) {
            assertTrue(watch.poll(List.of(server(80)), start.plusMillis(400L * read)).isEmpty());
        }
        assertTrue(watch.poll(List.of(server(20)), start.plusSeconds(5)).isEmpty());
    }

    @Test
    public void anUnannouncedChangeStaysPendingAndRecoveryFollowsTheAnnouncement() {
        var watch = new LagWatch(50, Duration.ZERO);
        var now = Instant.parse("2026-12-06T20:00:00Z");

        assertEquals(1, watch.poll(List.of(server(80)), now).size());
        var lagging = watch.poll(List.of(server(80)), now);
        assertEquals(List.of(new LagWatch.Change(server(80), true)), lagging);
        watch.announced(lagging);

        assertTrue(watch.poll(List.of(server(80)), now).isEmpty());
        assertEquals(List.of(new LagWatch.Change(server(20), false)), watch.poll(List.of(server(20)), now));
    }

    private static ServerRecord server(double mspt) {
        return new ServerRecord(new ServerIdentity("quicksg-1", "quicksg", "127.0.0.1", 25566),
                new ServerStatus(ServerState.LOBBY, 4, 8, 20, mspt), 0);
    }
}
