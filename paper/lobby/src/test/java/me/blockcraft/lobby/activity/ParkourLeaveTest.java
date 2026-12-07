package me.blockcraft.lobby.activity;

import org.bukkit.Location;
import org.bukkit.World;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Optional;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ParkourLeaveTest {

    private static final World WORLD = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> 1;
                default -> throw new AssertionError(method.getName());
            });

    private static final Optional<Location> LAST = Optional.of(new Location(WORLD, 0, 10, 0));
    private static final Optional<Location> NEXT = Optional.of(new Location(WORLD, 40, 20, 0));

    @Test
    public void aRunEndsOnlyFarFromBothTheLastAndTheNextCheckpoint() {
        assertFalse(Parkour.strayed(new Location(WORLD, 20, 15, 0), LAST, NEXT, 24));
        assertFalse(Parkour.strayed(new Location(WORLD, -20, 10, 0), LAST, NEXT, 24));
        assertFalse(Parkour.strayed(new Location(WORLD, 60, 20, 0), LAST, NEXT, 24));
        assertTrue(Parkour.strayed(new Location(WORLD, 0, 10, 30), LAST, NEXT, 24));
        assertTrue(Parkour.strayed(new Location(WORLD, 0, 10, 0), Optional.empty(), Optional.empty(), 24));
    }
}
