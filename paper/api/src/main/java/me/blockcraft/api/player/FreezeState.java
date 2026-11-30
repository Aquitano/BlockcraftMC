package me.blockcraft.api.player;

import org.bukkit.entity.Player;

/**
 * Whether staff froze a player in place. Core registers it with Bukkit's services; a plugin about to move a player
 * loads it there, and a server without one has nobody frozen.
 */
@FunctionalInterface
public interface FreezeState {

    boolean frozen(Player player);
}
