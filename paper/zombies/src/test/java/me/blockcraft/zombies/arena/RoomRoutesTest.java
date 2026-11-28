package me.blockcraft.zombies.arena;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RoomRoutesTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void anEnemyHeadsPastTheNextOpenDoorEvenOneThatNamesOnlyTheRoomItUnlocks() throws Exception {
        var file = temporary.newFile("routes.yml").toPath();
        Files.writeString(file, """
                origin: {x: 0, y: 0, z: 0}
                rooms:
                  yard: {bounds: {x1: 0, y1: 0, z1: 0, x2: 9, y2: 3, z2: 9}}
                  workshop: {bounds: {x1: 10, y1: 0, z1: 0, x2: 19, y2: 3, z2: 9}}
                  tower:
                    bounds: {x1: 20, y1: 0, z1: 0, x2: 29, y2: 3, z2: 9}
                    door: {x1: 19, y1: 0, z1: 4, x2: 19, y2: 2, z2: 6}
                    price: 750
                doors:
                  yard-workshop: {rooms: [yard, workshop], price: 750, box: {x1: 9, y1: 0, z1: 4, x2: 9, y2: 2, z2: 6}}
                windows: {}
                stations: {}
                """);
        var world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "equals" -> proxy == arguments[0];
                    case "getBlockAt" -> Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                            (block, call, ignored) -> switch (call.getName()) {
                                case "isPassable" -> true;
                                case "getY" -> arguments[1];
                                default -> null;
                            });
                    default -> null;
                });
        var arena = new ArenaMap(file, world);
        var routes = new RoomRoutes(() -> arena);
        var yard = new Location(world, 2, 0, 5);
        var tower = new Location(world, 25, 0, 5);

        arena.open(arena.doors().stream().filter(door -> door.id().equals("yard-workshop")).findFirst().orElseThrow());
        assertEquals(Optional.empty(), routes.next(yard, tower));
        assertEquals(yard.distance(tower), routes.length(yard, tower), 0);

        arena.doors().forEach(arena::open);
        assertEquals(Optional.of(new Location(world, 10.5, 0, 5.5)), routes.next(yard, tower));
        assertEquals(Optional.of(new Location(world, 20.5, 0, 5.5)), routes.next(new Location(world, 12, 0, 5), tower));
        assertTrue(routes.length(yard, tower) >= yard.distance(tower));
        assertEquals(Optional.empty(), routes.next(yard, new Location(world, 7, 0, 2)));
    }
}
