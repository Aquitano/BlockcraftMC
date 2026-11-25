package me.blockcraft.zombies.arena;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class BlockBoxTest {

    @Test
    public void invalidOrUnboundedRegionsAreRejectedBeforeTouchingTheWorld() {
        assertThrows(IllegalArgumentException.class, () -> new BlockBox(10, 0, 0, -10, 4, 4));
        assertThrows(IllegalArgumentException.class, () -> new BlockBox(0, 0, 0, 100000, 10, 100000));
    }

    @Test
    public void generatedRegionsMustFitInsideEveryPreflightBoundary() {
        var bounds = new BlockBox(-29, 95, -29, 29, 105, 29);
        assertTrue(bounds.contains(new BlockBox(-29, 95, -29, 29, 105, 29)));
        assertFalse(bounds.contains(new BlockBox(11, 96, -10, 40, 104, 10)));
        assertFalse(bounds.contains(new BlockBox(0, 94, 0, 0, 96, 0)));
        assertFalse(bounds.contains(new BlockBox(0, 96, -30, 0, 96, 0)));
    }

    @Test
    public void findReadsEveryChunkTheBoxCrossesAtNegativeCoordinates() {
        var stone = Set.of(List.of(-17, 1, -1), List.of(16, 2, 0), List.of(0, 0, 0), List.of(-18, 1, -1));
        var world = proxy(World.class, (method, arguments) -> switch (method) {
            case "getChunkAt" -> {
                int chunkX = (int) arguments[0];
                int chunkZ = (int) arguments[1];
                var snapshot = proxy(ChunkSnapshot.class, (read, at) -> stone.contains(List.of(
                        chunkX * 16 + (int) at[0], (int) at[1], chunkZ * 16 + (int) at[2])) ? Material.STONE : Material.AIR);
                yield proxy(Chunk.class, (ignored, flags) -> snapshot);
            }
            case "getBlockAt" -> proxy(Block.class, (ignored, none) -> List.of(arguments).toString());
            default -> throw new AssertionError(method);
        });

        var found = new BlockBox(-17, 0, -1, 16, 2, 0).find(world, type -> type == Material.STONE).stream()
                .map(Object::toString).collect(Collectors.toSet());

        assertEquals(Set.of("[-17, 1, -1]", "[16, 2, 0]", "[0, 0, 0]"), found);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (self, method, arguments) -> answer.apply(method.getName(), arguments));
    }
}
