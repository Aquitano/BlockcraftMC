package me.blockcraft.zombies.arena;

import io.papermc.paper.math.Position;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.block.Block;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArenaMapTest {

    private static final Path SILO7 = Path.of("../../worlds/silo7/blockcraft/Zombies/arena.yml");

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void everyBreachIsApproachedFromInsideAnEnclosedSpawnRoom() throws Exception {
        var arena = arena();
        for (var window : arena.windows()) {
            var bay = window.bay().orElseThrow();
            assertTrue(window.id(), bay.contains(window.spawn()));
            assertTrue(window.id(), bay.contains(window.approach()));
            assertFalse(window.id(), window.boards().contains(window.approach()));
            assertFalse(window.id(), bay.contains(window.entry()));
        }
    }

    @Test
    public void openingEveryWingKeepsPlayersOutOfSpawnRooms() throws Exception {
        var arena = arena();
        arena.rooms().forEach(room -> arena.unlock(room.id()));
        for (var window : arena.windows()) {
            assertFalse(window.id(), arena.enterable(window.spawn()));
            assertFalse(window.id(), arena.enterable(window.approach()));
            assertTrue(window.id(), arena.enterable(window.entry()));
        }
    }

    @Test
    public void aWindowClosesItsBoardsAndTheOpenCellsAboveThemUpToTheFirstClosedOne() {
        var boards = new BlockBox(8, 0, -16, 9, 1, -16);
        var bay = new BlockBox(5, 0, -24, 12, 5, -16);
        var window = new ArenaMap.Window("north", "yard", boards, new Location(null, 9, 0, -22.5), new Location(null, 9, 0, -13.5), Optional.of(bay));
        var opening = window.opening(cell -> cell.blockX() == 8 && cell.blockY() != 3);
        assertEquals(Set.of(Position.block(8, 0, -16), Position.block(9, 0, -16), Position.block(8, 1, -16), Position.block(9, 1, -16),
                Position.block(8, 2, -16)), Set.copyOf(opening));
        assertEquals(6, window.opening(cell -> true).stream().filter(cell -> cell.blockX() == 8).count());
        assertTrue(new ArenaMap.Window("north", "yard", boards, window.spawn(), window.entry(), Optional.empty()).opening(cell -> true).isEmpty());
    }

    @Test
    public void aWindowSealCoversItsBoardsButNoDoorwayOrEntryOnEitherMap() throws Exception {
        for (var arena : List.of(arena(), new ArenaMap(SILO7, world()))) {
            arena.rooms().forEach(room -> arena.unlock(room.id()));
            for (var window : arena.windows()) {
                var opening = window.opening(cell -> true);
                var boards = window.boards();
                assertEquals(window.id(), (boards.maxX() - boards.minX() + 1) * (boards.maxY() - boards.minY() + 1) * (boards.maxZ() - boards.minZ() + 1),
                        opening.stream().filter(boards::contains).count());
                assertTrue(window.id(), opening.stream().noneMatch(cell -> arena.doors().stream()
                        .anyMatch(door -> door.box().contains(cell.toCenter().toLocation(arena.world())))));
                assertFalse(window.id(), opening.contains(window.entry().toBlock()));
            }
        }
    }

    @Test
    public void everyNoteIsItsOwnBlockInsideItsRoom() throws Exception {
        var arena = arena();
        assertFalse(arena.notes().isEmpty());
        for (var note : arena.notes()) {
            var at = note.location();
            assertTrue(note.id(), arena.rooms().stream().anyMatch(room -> room.id().equals(note.room()) && room.bounds().contains(at)));
            assertTrue(note.id(), arena.stations().stream().noneMatch(station -> station.location().toVector().toBlockVector().equals(at.toVector().toBlockVector())));
            assertTrue(note.id(), arena.doors().stream().noneMatch(door -> door.box().contains(at)));
            assertTrue(note.id(), arena.windows().stream().noneMatch(window -> window.boards().contains(at)
                    || window.bay().map(bay -> bay.contains(at)).orElse(false)));
        }
    }

    @Test
    public void aDoorBetweenTwoRoomsUnlocksBoth() throws Exception {
        var file = temporary.newFile("doors.yml").toPath();
        Files.writeString(file, """
                origin: {x: 0, y: 0, z: 0}
                rooms:
                  yard: {bounds: {x1: 0, y1: 0, z1: 0, x2: 9, y2: 3, z2: 9}}
                  workshop: {bounds: {x1: 10, y1: 0, z1: 0, x2: 19, y2: 3, z2: 9}}
                  tower: {bounds: {x1: 20, y1: 0, z1: 0, x2: 29, y2: 3, z2: 9}}
                doors:
                  workshop-tower: {rooms: [workshop, tower], price: 750, box: {x1: 19, y1: 0, z1: 4, x2: 19, y2: 2, z2: 6}}
                windows: {}
                stations: {}
                """);
        var world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "equals" -> proxy == arguments[0];
                    case "getBlockAt" -> Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[] {Block.class},
                            (block, call, ignored) -> call.getName().equals("getY") ? arguments[1] : null);
                    default -> null;
                });
        var arena = new ArenaMap(file, world);
        var door = arena.doors().getFirst();
        assertEquals(3, arena.open(door).size());
        assertTrue(arena.opened(door));
        assertTrue(arena.unlocked("workshop"));
        assertTrue(arena.unlocked("tower"));
    }

    @Test
    public void silo7sPartsFloatOverTheNotesOfTheSideRoomsAndADrawTakesThreeRooms() {
        var quest = new ArenaMap(SILO7, world()).quest().orElseThrow();
        assertEquals(Set.of("workshop", "radio_tower", "greenhouse", "cold_store", "power"),
                quest.parts().stream().map(QuestSpots.Spot::room).collect(Collectors.toSet()));
        for (int seed = 0; seed < 20; seed++) {
            var drawn = quest.draw(3, new Random(seed));
            assertEquals(3, drawn.stream().map(QuestSpots.Spot::room).distinct().count());
        }
    }

    @Test
    public void aMapsOwnPartSpotsReplaceTheNotesAndADrawRepeatsARoomOnlyWhenItRunsOut() throws Exception {
        var yaml = YamlConfiguration.loadConfiguration(SILO7.toFile());
        yaml.set("quest.parts", List.of(Map.of("x", 0, "y", 1, "z", -40), Map.of("x", 5, "y", 1, "z", -45), Map.of("x", 40, "y", 1, "z", 0)));
        var file = temporary.newFile("silo7.yml").toPath();
        yaml.save(file.toFile());
        var quest = new ArenaMap(file, world()).quest().orElseThrow();
        assertEquals(List.of("workshop", "workshop", "greenhouse"), quest.parts().stream().map(QuestSpots.Spot::room).toList());
        assertEquals(3, quest.draw(3, new Random(1)).size());
        assertEquals(2, quest.draw(2, new Random(1)).stream().map(QuestSpots.Spot::room).distinct().count());
    }

    @Test
    public void silo7PutsBackTheWallTheLiftTheTunnelAndBothStairsItsQuestBreaks() {
        var quest = new ArenaMap(SILO7, world()).quest().orElseThrow();
        var lift = quest.lift();
        assertEquals(List.of(quest.wall(), lift.grate(), lift.hoist(), lift.rubble()), quest.broken().subList(0, 4));
        assertEquals(2, quest.galleryStairs().size());
        assertEquals(quest.galleryStairs(), quest.broken().subList(4, quest.broken().size()));
        assertTrue(lift.shaft().contains(lift.grate()));
        assertTrue(lift.tunnel().contains(lift.rubble()));
        assertFalse(lift.tunnel().contains(Position.block(lift.exit())));
        assertTrue(quest.galleryStairs().stream().noneMatch(stairs -> stairs.minY() < lift.bottom().getBlockY()));
    }

    @Test
    public void aussenpostenHasNoQuest() throws Exception {
        assertTrue(new ArenaMap(Path.of("../../worlds/zombies/blockcraft/Zombies/arena.yml"), world()).quest().isEmpty());
        assertTrue(arena().quest().isEmpty());
    }

    private static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, arguments) -> method.getName().equals("equals") && proxy == arguments[0]);
    }

    private ArenaMap arena() throws Exception {
        var file = temporary.newFile("arena.yml").toPath();
        try (var resource = getClass().getResourceAsStream("/arena.yml")) {
            Files.copy(resource, file, StandardCopyOption.REPLACE_EXISTING);
        }
        var world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, arguments) -> method.getName().equals("equals") && proxy == arguments[0]);
        return new ArenaMap(file, world);
    }
}
