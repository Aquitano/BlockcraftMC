package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArsenalSendsTest {

    private final ArsenalSends sends = new ArsenalSends();
    private final UUID player = UUID.randomUUID();

    @Test
    public void aRepeatedHelloIsAnsweredOnce() {
        assertTrue(sends.due(player, 100));
        sends.sent(player, 100);
        assertFalse(sends.due(player, 100));
        assertFalse(sends.due(player, 105));
    }

    @Test
    public void theModsOwnRetryIsAnsweredAgain() {
        sends.sent(player, 100);
        assertTrue(sends.due(player, 120));
        sends.forget(player);
        assertTrue(sends.due(player, 101));
    }
}
