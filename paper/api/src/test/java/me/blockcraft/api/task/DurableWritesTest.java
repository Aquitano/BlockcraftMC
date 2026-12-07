package me.blockcraft.api.task;

import org.junit.Test;
import org.slf4j.helpers.NOPLogger;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class DurableWritesTest {

    private static final class NoConnection extends RuntimeException {
    }

    private final List<Duration> pauses = new ArrayList<>();
    private final DurableWrites writes = new DurableWrites(() -> true, NOPLogger.NOP_LOGGER,
            failure -> failure instanceof NoConnection, pauses::add);

    @Test
    public void aWriteThatFoundNoConnectionIsTriedAgainAfterLongerPausesUntilItLands() {
        var attempts = new AtomicInteger();

        var stored = writes.retrying(() -> {
            if (attempts.incrementAndGet() <= 6) {
                throw new NoConnection();
            }
            return 42L;
        }).get();

        assertEquals(42L, (long) stored);
        assertEquals(List.of(1L, 2L, 4L, 8L, 10L, 10L), pauses.stream().map(Duration::toSeconds).toList());
    }

    @Test
    public void aWriteGivesUpAfterAMinuteOfPauses() {
        var lost = new NoConnection();

        assertSame(lost, assertThrows(NoConnection.class, writes.retrying(() -> {
            throw lost;
        })::get));
        assertEquals(List.of(1L, 2L, 4L, 8L, 10L, 10L, 10L, 10L), pauses.stream().map(Duration::toSeconds).toList());
    }

    @Test
    public void aWriteThatFailedAfterItWasSentIsNotTriedAgain() {
        var attempts = new AtomicInteger();
        var lost = new IllegalStateException("socket timeout");

        var write = writes.retrying(() -> {
            attempts.incrementAndGet();
            throw lost;
        });

        assertSame(lost, assertThrows(IllegalStateException.class, write::get));
        assertEquals(1, attempts.get());
        assertEquals(List.of(), pauses);
    }

    @Test
    public void aWriteIsPendingFromItsWrappingUntilItLandsOrFails() {
        var landing = writes.retrying(() -> { });
        var failing = writes.retrying(() -> {
            throw new IllegalStateException();
        });
        assertTrue(writes.pending());

        landing.run();
        assertTrue(writes.pending());
        assertThrows(IllegalStateException.class, failing::get);
        assertFalse(writes.pending());
    }
}
