package me.blockcraft.zombies.game;

import io.papermc.paper.math.BlockPosition;
import me.blockcraft.api.game.BlockChanges;
import me.blockcraft.zombies.arena.BlockBox;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.FallingBlock;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What Kammer 7's breakout tears down, each the replay-safe way: blocks change through {@link BlockChanges}, and the
 * fragments are falling blocks that vanish where they land instead of setting one.
 */
final class Rubble {

    private static final double WALL_FRAGMENTS = 0.2;
    private static final double STAIR_FRAGMENTS = 0.15;
    private static final double TUNNEL_FRAGMENTS = 0.3;
    /** Heard about 64 blocks away, so from anywhere in the shaft as well. */
    private static final float FAR = 4;
    private static final int DUST_PUFFS = 5;
    private static final BlockData DUST = Material.POLISHED_DEEPSLATE.createBlockData();

    private Rubble() {
    }

    /** The wall bursts, and a few of its blocks fly into the silo {@code toward} its middle. */
    static void shatter(World world, BlockBox wall, Location centre, Vector toward) {
        var blocks = standing(world, wall.blocks(world));
        BlockChanges.set(blocks.keySet(), Material.AIR);
        var random = ThreadLocalRandom.current();
        blocks.forEach((block, data) -> {
            var at = middle(block);
            world.spawnParticle(Particle.BLOCK, at, 6, 0.4, 0.4, 0.4, data);
            if (random.nextDouble() < WALL_FRAGMENTS) {
                fling(world, at, data, toward.clone().multiply(random.nextDouble(0.4, 0.9))
                        .add(new Vector(random.nextDouble(-0.2, 0.2), random.nextDouble(0.2, 0.5), random.nextDouble(-0.2, 0.2))));
            }
        });
        world.spawnParticle(Particle.EXPLOSION_EMITTER, centre, 2, 0.5, 2, 2);
        world.playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.HOSTILE, FAR, 0.5f);
        world.playSound(centre, Sound.ENTITY_WITHER_BREAK_BLOCK, SoundCategory.HOSTILE, FAR, 0.6f);
        world.playSound(centre, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.HOSTILE, FAR, 0.5f);
    }

    /** The blow that brings the stairs down. */
    static void quake(World world, Location at) {
        world.spawnParticle(Particle.EXPLOSION_EMITTER, at.clone().add(0, 2, 0), 1);
        world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, FAR, 0.5f);
        world.playSound(at, Sound.ENTITY_WARDEN_ATTACK_IMPACT, SoundCategory.BLOCKS, FAR, 0.5f);
        world.playSound(at, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, SoundCategory.BLOCKS, FAR, 0.5f);
    }

    /** One stage of the stairs gives way: its blocks go up in dust, some drop as fragments, and it crashes. */
    static void crumble(World world, List<BlockPosition> cells) {
        var blocks = standing(world, cells.stream().map(cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ())).toList());
        if (blocks.isEmpty()) {
            return;
        }
        BlockChanges.set(blocks.keySet(), Material.AIR);
        var random = ThreadLocalRandom.current();
        blocks.forEach((block, data) -> {
            var at = middle(block);
            world.spawnParticle(Particle.BLOCK, at, 4, 0.4, 0.4, 0.4, data);
            if (random.nextDouble() < STAIR_FRAGMENTS) {
                fling(world, at, data, new Vector(random.nextDouble(-0.15, 0.15), random.nextDouble(0, 0.2), random.nextDouble(-0.15, 0.15)));
            }
        });
        var first = middle(blocks.keySet().iterator().next());
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, first, 4, 1.5, 1, 1.5, 0.01, null, true);
        world.playSound(first, Sound.BLOCK_DEEPSLATE_BREAK, SoundCategory.BLOCKS, FAR, 0.5f);
        world.playSound(first, Sound.BLOCK_POLISHED_DEEPSLATE_FALL, SoundCategory.BLOCKS, FAR, 0.6f);
    }

    /** Dust still hanging where the stairs stood, so whoever arrives later sees what came down. */
    static void dust(World world, List<BlockPosition> cells) {
        if (cells.isEmpty()) {
            return;
        }
        var random = ThreadLocalRandom.current();
        for (int puff = 0; puff < DUST_PUFFS; puff++) {
            var at = cells.get(random.nextInt(cells.size())).toCenter().toLocation(world);
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, at, 1, 0.6, 0.6, 0.6, 0.005, null, true);
            world.spawnParticle(Particle.FALLING_DUST, at.add(0, 3, 0), 6, 1, 1, 1, 0, DUST, true);
        }
    }

    /** One stage of the tunnel caves in: rubble fills its open cells and spills a little {@code toward} the silo. */
    static void bury(World world, List<BlockPosition> cells, List<Material> palette, Vector toward) {
        var random = ThreadLocalRandom.current();
        var blocks = new LinkedHashMap<Block, BlockData>();
        cells.stream().map(cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ())).filter(block -> block.getType().isAir())
                .forEach(block -> blocks.put(block, palette.get(random.nextInt(palette.size())).createBlockData()));
        if (blocks.isEmpty()) {
            return;
        }
        BlockChanges.set(blocks);
        blocks.forEach((block, data) -> {
            var at = middle(block);
            world.spawnParticle(Particle.BLOCK, at, 6, 0.5, 0.5, 0.5, data);
            if (random.nextDouble() < TUNNEL_FRAGMENTS) {
                fling(world, at.add(toward), data, toward.clone().multiply(random.nextDouble(0.1, 0.3)).add(new Vector(0, random.nextDouble(0.1, 0.3), 0)));
            }
        });
        var first = middle(blocks.keySet().iterator().next());
        world.spawnParticle(Particle.EXPLOSION, first, 2, 1.5, 1, 0.5);
        world.playSound(first, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, 2, 0.6f);
        world.playSound(first, Sound.BLOCK_DEEPSLATE_BREAK, SoundCategory.BLOCKS, 2, 0.5f);
    }

    private static Map<Block, BlockData> standing(World world, List<Block> blocks) {
        var standing = new LinkedHashMap<Block, BlockData>();
        blocks.stream().filter(block -> block.getWorld().equals(world) && !block.getType().isAir()).forEach(block -> standing.put(block, block.getBlockData()));
        return standing;
    }

    private static Location middle(Block block) {
        return block.getLocation().add(0.5, 0.5, 0.5);
    }

    private static void fling(World world, Location at, BlockData data, Vector velocity) {
        world.spawn(at, FallingBlock.class, fragment -> {
            fragment.setBlockData(data);
            fragment.setCancelDrop(true);
            fragment.setDropItem(false);
            fragment.setHurtEntities(false);
            fragment.setPersistent(false);
            fragment.setVelocity(velocity);
        });
    }
}
