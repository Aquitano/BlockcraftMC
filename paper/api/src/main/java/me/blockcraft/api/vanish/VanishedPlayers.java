package me.blockcraft.api.vanish;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is vanished on this server, already while their join is handled: core hides a vanished joiner only at the
 * end of the join event, after the games have seated them, so the flag comes from {@code bc_vanished} with the
 * pre-login's {@link me.blockcraft.api.player.Arrivals} and follows every {@link VanishChangeEvent} from then on.
 */
public final class VanishedPlayers implements Listener {

    public static final String SEE_PERMISSION = "blockcraft.core.vanish.see";

    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();

    public boolean isVanished(Player player) {
        return vanished.contains(player.getUniqueId());
    }

    /**
     * Whether nothing about the player may reach the viewer, their name included: a vanished player is known only to
     * themselves, to staff who see through vanish and to whoever is vanished too.
     */
    public boolean hidesFrom(UUID player, Player viewer) {
        return vanished.contains(player) && !viewer.getUniqueId().equals(player)
                && !viewer.hasPermission(SEE_PERMISSION) && !vanished.contains(viewer.getUniqueId());
    }

    public void set(UUID player, boolean isVanished) {
        if (isVanished) {
            vanished.add(player);
        } else {
            vanished.remove(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVanishChange(VanishChangeEvent event) {
        set(event.getPlayer().getUniqueId(), event.isVanished());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        vanished.remove(event.getPlayer().getUniqueId());
    }
}
