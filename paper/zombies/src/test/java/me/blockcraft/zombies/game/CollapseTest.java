package me.blockcraft.zombies.game;

import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import me.blockcraft.zombies.arena.ArenaMap;
import me.blockcraft.zombies.arena.BlockBox;
import org.bukkit.World;
import org.bukkit.util.Vector;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CollapseTest {

    private static final Path SILO7 = Path.of("../../worlds/silo7/blockcraft/Zombies/arena.yml");
    private static final int ORIGIN = 64;

    @Test
    public void silo7sGalleryStairsComeDownStepByStepToTheFloorAndNothingElseDoes() {
        var quest = new ArenaMap(SILO7, world()).quest().orElseThrow();
        var stages = Collapse.stages(quest.galleryStairs(), CollapseTest::stair, quest.charge().toVector(), 20);
        var cells = stages.stream().flatMap(List::stream).toList();
        assertEquals(2 * 3 * 66, cells.size());
        assertEquals(cells.size(), Set.copyOf(cells).size());
        assertTrue(cells.stream().allMatch(cell -> cell.blockY() - ORIGIN >= -24 && stair(cell)));
        assertTrue(cells.contains(Position.block(9, ORIGIN - 14, -6)));
        assertTrue(cells.contains(Position.block(-5, ORIGIN - 24, 10)));
        assertTrue(stages.getFirst().stream().allMatch(cell -> cell.blockX() >= 9));
    }

    @Test
    public void itRipplesOutFromTheBlowAndLeavesAStageEmptyWhereNothingStands() {
        var from = new Vector(0.5, 0.5, 0.5);
        var row = Collapse.stages(List.of(new BlockBox(0, 0, 0, 9, 0, 0)), cell -> true, from, 3);
        assertEquals(List.of(List.of(cell(0), cell(1), cell(2)), List.of(cell(3), cell(4), cell(5)), List.of(cell(6), cell(7), cell(8), cell(9))), row);
        var gap = Collapse.stages(List.of(new BlockBox(0, 0, 0, 9, 0, 0)), cell -> cell.blockX() < 2 || cell.blockX() == 9, from, 3);
        assertEquals(List.of(List.of(cell(0), cell(1)), List.of(), List.of(cell(9))), gap);
        var collapse = new Collapse(row, 10, 100);
        assertEquals(row.getFirst(), collapse.due(100));
        assertEquals(List.of(), collapse.due(104));
        assertEquals(row.get(1), collapse.due(105));
        assertEquals(row.get(2), collapse.due(200));
        assertTrue(collapse.done());
    }

    /** Silo 7's generator: each step one lower than the last from the gallery at y -13, filled down to the floor. */
    private static boolean stair(BlockPosition cell) {
        int step = cell.blockX() >= 9 ? cell.blockZ() + 7 : 6 - cell.blockX();
        return cell.blockY() - ORIGIN <= -13 - step;
    }

    private static BlockPosition cell(int x) {
        return Position.block(x, 0, 0);
    }

    private static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, arguments) -> method.getName().equals("equals") && proxy == arguments[0]);
    }
}
