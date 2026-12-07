package me.blockcraft.api.vanish;

import org.bukkit.entity.Player;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VanishedPlayersTest {

    @Test
    public void aVanishedPlayerIsKnownOnlyToThemselvesToStaffWhoSeeThroughAndToTheVanished() {
        var vanished = new VanishedPlayers();
        var hidden = viewer(false);
        var alsoVanished = viewer(false);
        vanished.set(hidden.getUniqueId(), true);
        vanished.set(alsoVanished.getUniqueId(), true);

        assertTrue(vanished.hidesFrom(hidden.getUniqueId(), viewer(false)));
        assertFalse(vanished.hidesFrom(hidden.getUniqueId(), viewer(true)));
        assertFalse(vanished.hidesFrom(hidden.getUniqueId(), hidden));
        assertFalse(vanished.hidesFrom(hidden.getUniqueId(), alsoVanished));

        vanished.set(hidden.getUniqueId(), false);
        assertFalse(vanished.hidesFrom(hidden.getUniqueId(), viewer(false)));
    }

    private static Player viewer(boolean seesThroughVanish) {
        var id = UUID.randomUUID();
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "hasPermission" -> seesThroughVanish && VanishedPlayers.SEE_PERMISSION.equals(args[0]);
                    default -> throw new AssertionError(method.getName());
                });
    }
}
