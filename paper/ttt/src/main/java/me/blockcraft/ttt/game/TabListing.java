package me.blockcraft.ttt.game;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerShowEntityEvent;
import org.bukkit.plugin.Plugin;

import java.util.function.Predicate;

/**
 * While the round runs, a living player's tab list names only themselves, so that a death, a mask or a quit changes
 * nothing in it. The dead and the spectators list whoever they see, as everyone does again once the round is over.
 */
final class TabListing implements Listener {

    private final Predicate<Player> listsOnlySelf;

    TabListing(Plugin plugin, Predicate<Player> listsOnlySelf) {
        this.listsOnlySelf = listsOnlySelf;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void refresh() {
        for (var viewer : Bukkit.getOnlinePlayers()) {
            for (var other : Bukkit.getOnlinePlayers()) {
                apply(viewer, other);
            }
        }
    }

    // Paper's unlistPlayer ignores a player the viewer cannot see and listPlayer throws for one, so a shown player is sorted here.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onShow(PlayerShowEntityEvent event) {
        if (event.getEntity() instanceof Player other) {
            apply(event.getPlayer(), other);
        }
    }

    private void apply(Player viewer, Player other) {
        if (viewer.equals(other)) {
            return;
        }
        if (listsOnlySelf.test(viewer)) {
            viewer.unlistPlayer(other);
        } else if (!viewer.isListed(other) && viewer.canSee(other)) {
            viewer.listPlayer(other);
        }
    }
}
