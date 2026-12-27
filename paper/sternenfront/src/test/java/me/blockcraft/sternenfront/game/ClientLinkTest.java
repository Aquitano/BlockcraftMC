package me.blockcraft.sternenfront.game;

import org.bukkit.util.Vector;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ClientLinkTest {

    private static final Vector START = new Vector(0, 64, 0);
    private static final Vector EAST = new Vector(1, 0, 0);

    @Test
    public void aBoltReachesThePlayersNearAnyPartOfItsLine() {
        var farDownRange = new Vector(200, 64, 100);
        assertTrue(ClientLink.near(farDownRange, START, EAST, 250));
        assertFalse(ClientLink.near(farDownRange, START, EAST, 50));
        assertFalse(ClientLink.near(new Vector(-200, 64, 0), START, EAST, 250));
    }
}
