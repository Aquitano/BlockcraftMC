package me.blockcraft.zombies.arena;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Predicate;

public record BlockBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public BlockBox {
        long width = (long) maxX - minX + 1;
        long height = (long) maxY - minY + 1;
        long depth = (long) maxZ - minZ + 1;
        if (width <= 0 || height <= 0 || depth <= 0 || width > 128 || height > 128 || depth > 128
                || width * height * depth > 250_000) {
            throw new IllegalArgumentException("Arena box has invalid bounds or exceeds 250000 blocks");
        }
    }

    public boolean contains(Location location) {
        return location.getX() >= minX && location.getX() < maxX + 1
                && location.getY() >= minY && location.getY() < maxY + 1
                && location.getZ() >= minZ && location.getZ() < maxZ + 1;
    }

    public boolean contains(BlockBox other) {
        return other.minX >= minX && other.maxX <= maxX && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    public BoundingBox bounds() {
        return new BoundingBox(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
    }

    /** The blocks whose type passes {@code type}, read from one snapshot per chunk instead of one lookup per block. */
    public List<Block> find(World world, Predicate<Material> type) {
        var found = new ArrayList<Block>();
        var tested = new EnumMap<Material, Boolean>(Material.class);
        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                var snapshot = world.getChunkAt(chunkX, chunkZ).getChunkSnapshot(false, false, false);
                for (int x = Math.max(minX, chunkX << 4); x <= Math.min(maxX, chunkX << 4 | 15); x++) {
                    for (int z = Math.max(minZ, chunkZ << 4); z <= Math.min(maxZ, chunkZ << 4 | 15); z++) {
                        for (int y = minY; y <= maxY; y++) {
                            if (tested.computeIfAbsent(snapshot.getBlockType(x & 15, y, z & 15), type::test)) {
                                found.add(world.getBlockAt(x, y, z));
                            }
                        }
                    }
                }
            }
        }
        return found;
    }

    public List<Block> blocks(World world) {
        var blocks = new ArrayList<Block>();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    blocks.add(world.getBlockAt(x, y, z));
                }
            }
        }
        return blocks;
    }
}
