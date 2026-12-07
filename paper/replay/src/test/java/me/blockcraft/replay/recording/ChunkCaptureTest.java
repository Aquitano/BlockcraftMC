package me.blockcraft.replay.recording;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;

public class ChunkCaptureTest {

    @Test
    public void paletteUsesSourceHeightAndYzxOrder() {
        var world = UUID.randomUUID();
        var snapshot = (ChunkSnapshot) Proxy.newProxyInstance(ChunkSnapshot.class.getClassLoader(),
                new Class<?>[]{ChunkSnapshot.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getBlockType")) { return Material.STONE; }
                    if (!method.getName().equals("getBlockData")) { throw new AssertionError(method); }
                    return state(arguments[0] + ":" + arguments[1] + ":" + arguments[2], new AtomicInteger());
                });

        var chunk = MatchRecorder.chunk(7, new MatchRecorder.ChunkKey(world, -2, 3), snapshot, -64, 2);

        assertEquals(world, chunk.world());
        assertEquals(-64, chunk.minY());
        assertEquals(512, chunk.blocks().length);
        assertEquals("0:-64:0", chunk.palette().get(chunk.blocks()[0]));
        assertEquals("15:-64:0", chunk.palette().get(chunk.blocks()[15]));
        assertEquals("0:-64:1", chunk.palette().get(chunk.blocks()[16]));
        assertEquals("0:-63:0", chunk.palette().get(chunk.blocks()[256]));
    }

    @Test
    public void airNeverConstructsBlockDataAndUsesOnePaletteEntry() {
        var snapshot = (ChunkSnapshot) Proxy.newProxyInstance(ChunkSnapshot.class.getClassLoader(),
                new Class<?>[]{ChunkSnapshot.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getBlockType")) { return Material.AIR; }
                    throw new AssertionError("Air capture must not request " + method.getName());
                });

        var chunk = MatchRecorder.chunk(0, new MatchRecorder.ChunkKey(UUID.randomUUID(), 0, 0), snapshot, -64, 384);

        assertEquals(List.of("minecraft:air"), chunk.palette());
        assertEquals(16, chunk.height());
        assertEquals(16 * 256, chunk.blocks().length);
    }

    @Test
    public void airAboveAndBelowTheMapIsLeftOutBySection() {
        var snapshot = (ChunkSnapshot) Proxy.newProxyInstance(ChunkSnapshot.class.getClassLoader(),
                new Class<?>[]{ChunkSnapshot.class}, (proxy, method, arguments) -> {
                    int y = (int) arguments[1];
                    if (method.getName().equals("getBlockType")) { return y == 70 || y == 100 ? Material.STONE : Material.AIR; }
                    return state("minecraft:stone", new AtomicInteger());
                });

        var chunk = MatchRecorder.chunk(0, new MatchRecorder.ChunkKey(UUID.randomUUID(), 0, 0), snapshot, -64, 384);

        assertEquals(64, chunk.minY());
        assertEquals(48, chunk.height());
        assertEquals(48 * 256, chunk.blocks().length);
        assertEquals("minecraft:stone", chunk.palette().get(chunk.blocks()[(70 - 64) * 256]));
        assertEquals("minecraft:stone", chunk.palette().get(chunk.blocks()[(100 - 64) * 256]));
        assertEquals("minecraft:air", chunk.palette().get(chunk.blocks()[(85 - 64) * 256]));
    }

    @Test
    public void repeatedStateIsWrittenOutOnce() {
        var written = new AtomicInteger();
        var snapshot = (ChunkSnapshot) Proxy.newProxyInstance(ChunkSnapshot.class.getClassLoader(),
                new Class<?>[]{ChunkSnapshot.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getBlockType")) { return Material.STONE; }
                    return state("minecraft:stone", written);
                });

        var chunk = MatchRecorder.chunk(0, new MatchRecorder.ChunkKey(UUID.randomUUID(), 0, 0), snapshot, 0, 4);

        assertEquals(List.of("minecraft:stone"), chunk.palette());
        assertEquals(1, written.get());
    }

    private static BlockData state(String data, AtomicInteger written) {
        return (BlockData) Proxy.newProxyInstance(BlockData.class.getClassLoader(), new Class<?>[]{BlockData.class},
                (block, accessor, values) -> switch (accessor.getName()) {
                    case "getAsString" -> {
                        written.incrementAndGet();
                        yield data;
                    }
                    case "hashCode" -> data.hashCode();
                    case "equals" -> values[0] instanceof BlockData other && Proxy.isProxyClass(other.getClass())
                            && data.equals(other.toString());
                    case "toString" -> data;
                    default -> throw new AssertionError(accessor);
                });
    }
}
