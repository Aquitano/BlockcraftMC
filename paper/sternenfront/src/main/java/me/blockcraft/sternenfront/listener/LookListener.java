package me.blockcraft.sternenfront.listener;

import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Where the server believes each player looks, which blaster shots are checked against. Paper remembers a teleport's
 * yaw as given, while the client answers with it wrapped into -180 to 180, and on that mismatch Paper drops the
 * player's next turn. The map's spawns face 180 and 270, and a direction's yaw runs to 360, so every teleport's yaw is
 * wrapped first.
 */
public final class LookListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        var to = event.getTo().clone();
        to.setYaw(Location.normalizeYaw(to.getYaw()));
        event.setTo(to);
    }
}
