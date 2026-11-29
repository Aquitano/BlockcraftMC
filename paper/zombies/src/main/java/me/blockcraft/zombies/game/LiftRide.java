package me.blockcraft.zombies.game;

import me.blockcraft.api.game.BlockChanges;
import me.blockcraft.zombies.arena.BlockBox;
import me.blockcraft.zombies.arena.QuestSpots;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The freight lift's ride down. Its grate turns into an invisible floor that nothing else falls through and its hoist
 * goes, while a copy of both waits at the top, jolting and creaking, then glides down the shaft with the hoist's chain
 * playing out after it. Every rider sits on a seat of their own that glides along and lets nobody off. At the bottom
 * the platform lands, the riders stand at the lift's foot, the copies go and the grate and hoist are back as they were.
 */
final class LiftRide {

    /**
     * The seats and the platform come down in one teleport the client draws over the whole glide, at most this long:
     * a teleport of a vehicle drags its rider along, and Grim counts each one the rider's client does not accept, which
     * a seat moved every other tick did dozens of times a ride.
     */
    static final int LONGEST_GLIDE_TICKS = 59;
    /** The riders stay seated this long after the glide, so every client has drawn the platform down. */
    private static final int SETTLE_TICKS = 4;
    /** A standing player's box, which must land clear of the posts at the lift's foot. */
    private static final double WIDTH = 0.6;
    private static final double HEIGHT = 1.8;
    /** Minecraft's vehicle attachment for players: a rider's feet sit this far below their seat. */
    private static final double RIDER_DROP = 0.6;
    /** The copy stops this far above the floor it lands on, so the two tops do not flicker into each other. */
    private static final double LANDED_ABOVE = 0.02;
    private static final double EDGE = 0.35;
    private static final double REGRIP = 3;
    private static final int STATUS_TICKS = 20;
    private static final int JOLT_TICKS = 9;
    private static final int CHAIN_TICKS = 4;
    private static final int WINCH_TICKS = 6;
    private static final int CREAK_TICKS = 15;

    private record Rider(Player player, BlockDisplay seat, Vector offset) { }

    private final ZombiesGame game;
    private final QuestSpots.Lift lift;
    private final World world;
    private final int start;
    private final int hold;
    private final int glide;
    private final double depth;
    private final Location origin;
    private final BlockDisplay root;
    private final Map<Block, BlockData> grate;
    private final Map<Block, BlockData> hoist;
    private final Optional<Block> cable;
    private final List<BlockDisplay> copies = new ArrayList<>();
    private final Map<UUID, Rider> riders = new LinkedHashMap<>();
    private int unwound;
    private boolean descending;
    private boolean releasing;
    private boolean over;

    /**
     * It waits at the top for {@code hold} ticks, at least one so the riders are not seated and moved in the same tick,
     * then glides down for {@code glide}, at most {@link #LONGEST_GLIDE_TICKS}.
     */
    LiftRide(ZombiesGame game, QuestSpots.Lift lift, List<Player> aboard, int hold, int glide, int tick) {
        this.game = game;
        this.lift = lift;
        this.hold = Math.max(1, hold);
        this.glide = Math.clamp(glide, 1, LONGEST_GLIDE_TICKS);
        this.start = tick;
        world = lift.top().getWorld();
        var floor = lift.grate();
        origin = new Location(world, (floor.minX() + floor.maxX() + 1) / 2.0, floor.maxY() + 1, (floor.minZ() + floor.maxZ() + 1) / 2.0);
        depth = lift.top().getY() - lift.bottom().getY() - LANDED_ABOVE;
        root = seat(origin);
        grate = solid(floor);
        hoist = solid(lift.hoist());
        cable = hoist.keySet().stream().max(Comparator.comparingInt(Block::getY));
        grate.forEach(this::copy);
        hoist.forEach(this::copy);
        BlockChanges.set(grate.keySet(), Material.BARRIER);
        BlockChanges.set(hoist.keySet(), Material.AIR);
        aboard.forEach(this::board);
        world.playSound(origin, Sound.BLOCK_PISTON_CONTRACT, SoundCategory.BLOCKS, 2, 0.5f);
        world.playSound(origin, Sound.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 1.5f, 0.6f);
    }

    /** How far down it glided, from 0 at the top to 1 at the bottom, as the client draws it. */
    double progress(int tick) {
        return Math.clamp((tick - start - hold) / (double) glide, 0, 1);
    }

    int arrivesAt() {
        return start + hold + glide;
    }

    boolean riding(Player player) {
        return !releasing && riders.containsKey(player.getUniqueId());
    }

    /** Whether {@code player} must stay on {@code vehicle}, their seat, as the lift lets nobody off on the way. */
    boolean holds(Player player, Entity vehicle) {
        var rider = riders.get(player.getUniqueId());
        return !releasing && rider != null && rider.seat().equals(vehicle) && inGame(player);
    }

    /** Holds, glides and lands, then sets the riders down and goes; whether it still runs. */
    boolean tick(int tick) {
        int age = tick - start;
        int landed = hold + glide;
        if (over) {
            return false;
        }
        if (age >= landed + SETTLE_TICKS) {
            land();
            return false;
        }
        // Leaving a vehicle moves the player as well, and Grim refuses the second of two moves in one tick.
        if (age == landed + SETTLE_TICKS - 1) {
            releasing = true;
            riders.values().forEach(rider -> rider.player().leaveVehicle());
            return true;
        }
        keep(age);
        if (!descending && age >= hold) {
            descend();
        }
        if (age >= hold) {
            unwind(drop(age));
        }
        if (age == landed) {
            thud();
        }
        sound(age);
        return true;
    }

    /** Takes the copies and seats away and puts the grate and hoist back, wherever the ride was. */
    void clear() {
        if (over) {
            return;
        }
        over = true;
        releasing = true;
        riders.values().forEach(rider -> rider.seat().remove());
        copies.forEach(Entity::remove);
        root.remove();
        BlockChanges.set(grate);
        BlockChanges.set(hoist);
    }

    private void board(Player player) {
        var feet = player.getLocation();
        var shaft = lift.shaft();
        double x = Math.clamp(feet.getX(), shaft.minX() + EDGE, shaft.maxX() + 1 - EDGE);
        double z = Math.clamp(feet.getZ(), shaft.minZ() + EDGE, shaft.maxZ() + 1 - EDGE);
        var offset = new Vector(x - origin.getX(), RIDER_DROP, z - origin.getZ());
        var spot = origin.clone().add(offset);
        spot.setYaw(feet.getYaw());
        spot.setPitch(feet.getPitch());
        var seat = seat(spot);
        player.teleport(spot);
        seat.addPassenger(player);
        riders.put(player.getUniqueId(), new Rider(player, seat, offset));
    }

    /** A rider thrown off their seat by anything else climbs back on while close; one who left the run is let go. */
    private void keep(int age) {
        for (var iterator = riders.values().iterator(); iterator.hasNext(); ) {
            var rider = iterator.next();
            var player = rider.player();
            if (rider.seat().equals(player.getVehicle())) {
                if (age % STATUS_TICKS == 2) {
                    game.status(player, game.messages().get("quest.riding"));
                }
                continue;
            }
            if (player.isOnline() && inGame(player) && player.getWorld().equals(world)
                    && player.getLocation().distanceSquared(rider.seat().getLocation()) <= REGRIP * REGRIP) {
                rider.seat().addPassenger(player);
                continue;
            }
            rider.seat().remove();
            iterator.remove();
        }
    }

    /** The platform and every seat set off for the bottom at once, each in its single teleport. */
    private void descend() {
        descending = true;
        var bottom = origin.clone().subtract(0, depth, 0);
        root.teleport(bottom);
        riders.values().forEach(rider -> rider.seat().teleport(bottom.clone().add(rider.offset())));
        world.playSound(origin, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 2, 0.5f);
        world.playSound(origin, Sound.ENTITY_IRON_GOLEM_DAMAGE, SoundCategory.BLOCKS, 1.5f, 0.5f);
    }

    /** How far down the client draws the platform: it glides at an even pace. */
    private double drop(int age) {
        return depth * progress(start + age);
    }

    /** The chain feeds down from the beam as the platform sinks, one link more for each block it went. */
    private void unwind(double drop) {
        cable.ifPresent(top -> {
            while (unwound < Math.floor(drop)) {
                unwound++;
                copy(top.getRelative(0, unwound, 0), hoist.get(top));
            }
        });
    }

    /** Everyone still in the run steps off where they rode, unless a wall stands there, then at the foot's middle. */
    private void land() {
        clear();
        for (var rider : riders.values()) {
            var player = rider.player();
            if (!player.isOnline() || !inGame(player) || !player.getWorld().equals(world)) {
                continue;
            }
            var looking = player.getLocation();
            var spot = new Location(world, origin.getX() + rider.offset().getX(), lift.bottom().getY(), origin.getZ() + rider.offset().getZ());
            if (world.hasCollisionsIn(BoundingBox.of(spot.clone().add(-WIDTH / 2, 0, -WIDTH / 2), spot.clone().add(WIDTH / 2, HEIGHT, WIDTH / 2)))) {
                spot = lift.bottom().clone();
            }
            spot.setYaw(looking.getYaw());
            spot.setPitch(looking.getPitch());
            game.place(player, spot);
        }
    }

    /** The platform hits the bottom with a crash and a cloud of dust. */
    private void thud() {
        var bottom = lift.bottom();
        var floor = bottom.clone().subtract(0, 1, 0).getBlock().getBlockData();
        var shaft = lift.shaft();
        double spread = (shaft.maxX() - shaft.minX() + 1) / 2.0;
        world.spawnParticle(Particle.BLOCK, bottom.clone().add(0, 0.2, 0), 60, spread, 0.1, spread, floor);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, bottom.clone().add(0, 0.5, 0), 12, spread, 0.3, spread, 0.02);
        world.playSound(bottom, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 1.5f, 0.5f);
        world.playSound(bottom, Sound.BLOCK_HEAVY_CORE_PLACE, SoundCategory.BLOCKS, 1.5f, 0.6f);
        world.playSound(bottom, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 1.5f, 0.5f);
    }

    /**
     * At the top the brakes jolt against the chain and the frame creaks while sparks fly from the grate's corners; on
     * the way down the chain rattles and the winch above grinds.
     */
    private void sound(int age) {
        var random = ThreadLocalRandom.current();
        var at = origin.clone().subtract(0, drop(age), 0);
        if (age < hold) {
            if (age % JOLT_TICKS == JOLT_TICKS - 1) {
                world.playSound(at, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.7f, (float) random.nextDouble(0.45, 0.6));
                world.playSound(at, Sound.BLOCK_CHAIN_STEP, SoundCategory.BLOCKS, 1.5f, 0.5f);
                sparks(at);
            }
            if (age % CREAK_TICKS == CREAK_TICKS / 2) {
                world.playSound(at, random.nextBoolean() ? Sound.BLOCK_IRON_TRAPDOOR_CLOSE : Sound.BLOCK_COPPER_GRATE_HIT, SoundCategory.BLOCKS, 1.2f, 0.5f);
            }
            return;
        }
        if (age >= hold + glide) {
            return;
        }
        if (age % CHAIN_TICKS == 0) {
            world.playSound(at, Sound.BLOCK_CHAIN_STEP, SoundCategory.BLOCKS, 1.2f, (float) random.nextDouble(0.6, 0.8));
        }
        if (age % WINCH_TICKS == 0) {
            cable.ifPresent(top -> world.playSound(top.getLocation().add(0.5, 2, 0.5), Sound.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, 1, 0.5f));
        }
        if (age % CREAK_TICKS == CREAK_TICKS / 2) {
            world.playSound(at, random.nextBoolean() ? Sound.BLOCK_IRON_TRAPDOOR_CLOSE : Sound.BLOCK_COPPER_GRATE_HIT, SoundCategory.BLOCKS, 1.2f, 0.5f);
        }
    }

    private void sparks(Location at) {
        var shaft = lift.shaft();
        for (double x : new double[] {shaft.minX() + 0.1, shaft.maxX() + 0.9}) {
            for (double z : new double[] {shaft.minZ() + 0.1, shaft.maxZ() + 0.9}) {
                world.spawnParticle(Particle.ELECTRIC_SPARK, x, at.getY() + 0.1, z, 6, 0.1, 0.05, 0.1, 0.08);
            }
        }
        cable.ifPresent(top -> world.spawnParticle(Particle.SMOKE, top.getLocation().add(0.5, 1.5, 0.5), 4, 0.2, 0.1, 0.2, 0.01));
    }

    private boolean inGame(Player player) {
        return game.fighting(player) || game.downed(player);
    }

    private Map<Block, BlockData> solid(BlockBox box) {
        var blocks = new LinkedHashMap<Block, BlockData>();
        box.blocks(world).stream().filter(block -> !block.getType().isAir()).forEach(block -> blocks.put(block, block.getBlockData()));
        return blocks;
    }

    /** A copy of {@code block} riding the platform, placed where the block stands as the ride begins. */
    private void copy(Block block, BlockData data) {
        var translation = new Vector3f((float) (block.getX() - origin.getX()), (float) (block.getY() - origin.getY()),
                (float) (block.getZ() - origin.getZ()));
        var piece = world.spawn(root.getLocation(), BlockDisplay.class, display -> {
            display.setBlock(data);
            display.setPersistent(false);
            display.setTransformation(new Transformation(translation, new Quaternionf(), new Vector3f(1), new Quaternionf()));
        });
        root.addPassenger(piece);
        copies.add(piece);
    }

    private BlockDisplay seat(Location at) {
        return world.spawn(at, BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setTeleportDuration(glide);
        });
    }
}
