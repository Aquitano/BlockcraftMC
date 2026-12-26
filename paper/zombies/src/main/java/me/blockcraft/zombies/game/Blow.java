package me.blockcraft.zombies.game;

import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * One hit a fighter lands on an enemy from {@code from}: {@code body} and {@code head} damage, dealt by {@code count}
 * of {@code kind}, such as the pellets of one shotgun blast that struck it.
 */
public record Blow(Player shooter, Vector from, double body, double head, Kind kind, int count) {

    public enum Kind { PELLET, FLAME, BURN, KNIFE, GRENADE }

    public double damage() {
        return body + head;
    }
}
