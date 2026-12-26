package me.blockcraft.api.game;

import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;

public final class LegacyBow implements Listener {

    private static final double MAX_SPEED = 3;

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onShot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player shooter && CombatStyle.of(shooter) == CombatStyle.LEGACY
                && event.getBow() != null && event.getBow().getType() == Material.BOW
                && event.getProjectile() instanceof AbstractArrow arrow) {
            // Paper sets the arrow's rotation before adding the shooter's movement. Its angles have opposite signs.
            var launch = arrow.getLocation();
            launch.setYaw(-launch.getYaw());
            launch.setPitch(-launch.getPitch());
            arrow.setVelocity(launch.getDirection().multiply(MAX_SPEED * event.getForce()));
        }
    }
}
