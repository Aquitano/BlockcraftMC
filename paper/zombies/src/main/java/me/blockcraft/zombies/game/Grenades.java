package me.blockcraft.zombies.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.Items;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Grenades come only from the power-up and sit in the fourth slot. A right click throws one; it bursts where it lands
 * and hurts every enemy within the radius that it can see, less towards the edge; a boss it only shakes, wearing down
 * its stance. Its damage grows with the wave's enemy health, so a late grenade still clears a crowd.
 */
public final class Grenades {

    static final int SLOT = 3;
    private static final Material ITEM = Material.FIRE_CHARGE;
    private final ZombiesGame game;
    private final Map<UUID, Thrown> flying = new HashMap<>();

    private record Thrown(Snowball grenade, UUID thrower) { }

    Grenades(ZombiesGame game) {
        this.game = game;
    }

    public boolean holding(Player player) {
        var survivor = game.survivor(player);
        return survivor != null && survivor.grenades() > 0 && player.getInventory().getHeldItemSlot() == SLOT;
    }

    void give(Player player, int count) {
        var survivor = game.survivor(player);
        if (survivor != null) {
            survivor.addGrenades(count, game.config().grenades().max());
            render(player);
        }
    }

    void render(Player player) {
        int count = game.survivor(player).grenades();
        player.getInventory().setItem(SLOT, count == 0 ? null : Items.of(ITEM, count)
                .name(game.messages(player).get("weapon.grenade")).lore(game.messages(player).get("weapon.grenade-lore")).build());
    }

    public void toss(Player player) {
        var survivor = game.survivor(player);
        if (!game.inWave()) {
            return;
        }
        var hold = game.enemies().abilities().hold(player);
        if (hold.isPresent()) {
            BlockcraftApi.get().notifications().feedback(player, game.messages(player).get(hold.get()));
            return;
        }
        if (!survivor.useGrenade()) {
            return;
        }
        render(player);
        var eye = player.getEyeLocation();
        var grenade = player.getWorld().spawn(eye, Snowball.class, snowball -> {
            snowball.setItem(Items.of(ITEM).build());
            snowball.setShooter(player);
            snowball.setPersistent(false);
            snowball.setVelocity(eye.getDirection().multiply(game.config().grenades().speed()));
        });
        flying.put(grenade.getUniqueId(), new Thrown(grenade, player.getUniqueId()));
        player.swingMainHand();
        player.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 1, 0.6f);
    }

    /** The burst sits a little off the face it hit, so its sight lines start in the open, not inside that block. */
    public void landed(Projectile projectile, Optional<BlockFace> face) {
        var thrown = flying.remove(projectile.getUniqueId());
        if (thrown == null) {
            return;
        }
        var config = game.config().grenades();
        var center = projectile.getLocation().add(face.map(BlockFace::getDirection).orElse(new Vector(0, 1, 0)).multiply(0.3));
        var world = center.getWorld();
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 1);
        var thrower = game.fighters().stream().filter(player -> player.getUniqueId().equals(thrown.thrower())).findFirst();
        if (thrower.isEmpty()) {
            return;
        }
        double damage = config.damage() * game.enemies().healthMultiplier();
        for (var mob : game.enemies().living()) {
            if (!mob.getWorld().equals(world)) {
                continue;
            }
            var body = mob.getLocation().add(0, mob.getHeight() / 2, 0);
            double distance = body.distance(center);
            if (distance <= config.radius() && (distance < 0.5
                    || world.rayTraceBlocks(center, body.toVector().subtract(center.toVector()), distance, FluidCollisionMode.NEVER, true) == null)) {
                game.enemies().blast(thrower.get(), mob, center.toVector(), damage * (1 - 0.5 * distance / config.radius()));
            }
        }
    }

    void tick() {
        flying.values().removeIf(thrown -> !thrown.grenade().isValid());
    }
}
