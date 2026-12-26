package me.blockcraft.api.world;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.generator.ChunkGenerator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public final class Worlds {

    private Worlds() {
    }

    public static World createArena(NamespacedKey key) {
        return createArena(creator(key, new ChunkGenerator() { }));
    }

    /**
     * The world {@code key} with only {@code generator}'s terrain, and the void biome wherever the generator sets none.
     * With the normal type, Paper would still compute overworld noise for every chunk and place strongholds, then throw
     * the work away.
     */
    public static WorldCreator creator(NamespacedKey key, ChunkGenerator generator) {
        return WorldCreator.ofKey(key).type(WorldType.FLAT).generateStructures(false).generator(generator);
    }

    /** An arena from {@code creator}, whose generator decides the terrain; time, weather and mobs stand still. */
    public static World createArena(WorldCreator creator) {
        var world = Objects.requireNonNull(creator.createWorld(), "Could not create arena " + creator.name());
        settle(world);
        return world;
    }

    /** Stops time, weather and mobs in a world that was loaded rather than created as an arena. */
    public static void settle(World world) {
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
        world.setGameRule(GameRules.LOCATOR_BAR, false);
        setTime(world, 6000);
        world.setStorm(false);
        world.setThundering(false);
    }

    /**
     * Throws away what is left of the dimension {@code key} from the last start, unloading it first if it is
     * loaded, so that the next {@link WorldCreator} for it starts from nothing. A game that plays one round per start
     * builds its map into a fresh world this way instead of clearing the old one block by block.
     */
    public static void discard(NamespacedKey key) {
        var loaded = Bukkit.getWorld(key);
        if (loaded != null) {
            Bukkit.unloadWorld(loaded, false);
        }
        deleteRecursively(folder(key));
    }

    /**
     * Deletes the folder of the unloaded dimension {@code key} off the main thread, where deleting the many region
     * files of a generated world would stall the tick; the future completes once it is gone. The folder is resolved
     * on the calling thread, the main one.
     */
    public static CompletableFuture<Void> deleteInBackground(NamespacedKey key) {
        var folder = folder(key);
        return CompletableFuture.runAsync(() -> deleteRecursively(folder),
                task -> Thread.ofVirtual().name("world-delete-" + key.getKey()).start(task));
    }

    private static Path folder(NamespacedKey key) {
        return Bukkit.getWorldContainer().toPath().resolve(Bukkit.getWorlds().getFirst().getName())
                .resolve("dimensions").resolve(key.getNamespace()).resolve(key.getKey());
    }

    private static void deleteRecursively(Path path) {
        if (Files.notExists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            for (var each : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(each);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete the dimension " + path, e);
        }
    }

    /**
     * Paper 26.2 throws on setTime in worlds without a world clock (the nether). There is no public "has clock"
     * check, so isFixedTime stands in for it; the two coincide for the vanilla dimensions.
     */
    public static void setTime(World world, long ticks) {
        if (!world.isFixedTime()) {
            world.setTime(ticks);
        }
    }

    /**
     * Removes what a round leaves behind - dropped items, projectiles, orbs, primed TNT, falling blocks, effect
     * clouds and mobs that vanilla would despawn anyway. Map decoration (paintings, displays, boats, end crystals,
     * named or AI-less mobs) is kept, as is anything {@code keep} claims.
     */
    public static void removeLeftovers(World world, Predicate<Entity> keep) {
        for (Entity entity : world.getEntities()) {
            if (isLeftover(entity) && !keep.test(entity)) {
                entity.remove();
            }
        }
    }

    private static boolean isLeftover(Entity entity) {
        return entity instanceof Item
                || entity instanceof Projectile
                || entity instanceof ExperienceOrb
                || entity instanceof TNTPrimed
                || entity instanceof FallingBlock
                || entity instanceof AreaEffectCloud
                || (entity instanceof Mob mob && !mob.isPersistenceRequired());
    }
}
