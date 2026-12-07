package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArsenalSendsTest {

    private static final long MS = 1_000_000;

    private final ArsenalSends sends = new ArsenalSends();
    private final UUID player = UUID.randomUUID();

    @Test
    public void aRepeatedHelloIsAnsweredOnce() {
        assertTrue(sends.answers(player, 1000 * MS));
        assertFalse(sends.answers(player, 1000 * MS));
        assertFalse(sends.answers(player, 1100 * MS));
    }

    @Test
    public void theModsOwnRetryIsAnsweredEvenWhenItComesEarly() {
        assertTrue(sends.answers(player, 1000 * MS));
        assertTrue(sends.answers(player, 1300 * MS));
    }

    @Test
    public void aNewConnectionsFirstHelloIsAnswered() {
        assertTrue(sends.answers(player, 1000 * MS));
        sends.forget(player);
        assertTrue(sends.answers(player, 1001 * MS));
    }
}
