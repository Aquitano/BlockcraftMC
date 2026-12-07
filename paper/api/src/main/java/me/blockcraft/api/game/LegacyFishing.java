package me.blockcraft.api.game;

import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class LegacyFishing implements Listener {

    private static final double CAST_SPEED = 1.5;
    private static final double CAST_SPREAD = 0.0075;
    private static final double GRAVITY = 0.04;
    private static final double DRAG = 0.92;
    private static final int FULL_HIT_MARGIN_AGE = 8;
    private static final int CATCH_WEAR = 3;
    private static final NamespacedKey NATIVE_FLIGHT = new NamespacedKey("blockcraft", "native_fishing_flight");

    private final Map<FishHook, Integer> flying = new HashMap<>();

    public static void useNativeFlight(FishHook hook) {
        hook.getPersistentDataContainer().set(NATIVE_FLIGHT, PersistentDataType.BOOLEAN, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        var player = event.getPlayer();
        if (CombatStyle.of(player) != CombatStyle.LEGACY) {
            return;
        }
        var hook = event.getHook();
        if (event.getState() == PlayerFishEvent.State.FISHING && !hook.getPersistentDataContainer().has(NATIVE_FLIGHT)) {
            // Paper spawns the hook ahead of the actual cast yaw. Player locations report the head yaw, which can lag.
            var direction = new Vector(hook.getX() - player.getX(), 0, hook.getZ() - player.getZ()).normalize();
            double pitch = Math.toRadians(player.getPitch());
            direction.multiply(Math.cos(pitch)).setY(-Math.sin(pitch));
            var random = ThreadLocalRandom.current();
            var spread = new Vector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).multiply(CAST_SPREAD);
            var cast = direction.add(spread).multiply(CAST_SPEED);
            // Paper moves the hook after applying gravity. In 1.8 the first move used the full launch velocity.
            hook.setVelocity(cast.setY(cast.getY() + hook.getDefaultGravity()));
            // Paper grows the collision margin to 0.3 blocks by tick 8. In 1.8 that margin applied from the first tick.
            hook.setTicksLived(FULL_HIT_MARGIN_AGE);
            flying.put(hook, hook.getTicksLived());
        } else if (event.getState() == PlayerFishEvent.State.CAUGHT_ENTITY && event.getCaught() instanceof Player) {
            event.setCancelled(true);
            hook.remove();
            if (event.getHand() != null) {
                player.damageItemStack(event.getHand(), CATCH_WEAR);
            }
        }
    }

    @EventHandler
    public void onTickStart(ServerTickStartEvent event) {
        var hooks = flying.entrySet().iterator();
        while (hooks.hasNext()) {
            var flight = hooks.next();
            var hook = flight.getKey();
            if (!hook.isValid() || hook.isOnGround() || hook.getState() != FishHook.HookState.UNHOOKED
                    || hook.getVelocity().lengthSquared() == 0) {
                hooks.remove();
            } else if (hook.getTicksLived() != flight.getValue() && !hook.isInWater()) {
                // In 1.8 each move was followed by gravity and then drag.
                var velocity = hook.getVelocity();
                hook.setVelocity(velocity.setY(velocity.getY() + hook.getDefaultGravity() - GRAVITY * DRAG));
                flight.setValue(hook.getTicksLived());
            }
        }
    }
}
