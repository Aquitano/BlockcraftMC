package me.blockcraft.zombies.game;

import org.bukkit.block.Block;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.util.Vector;

import java.util.List;

/** What a special kind does beyond chasing and biting. {@link Enemies} calls each hook for the enemy's kind. */
interface Ability {

    Ability NONE = new Ability() { };

    default void equip(Mob mob, EntityEquipment equipment) { }

    /** It joined the wave, dressed and at full health. */
    default void spawned(Enemies.Enemy enemy) { }

    /** How many of the kind come through a window at once, each one enemy of the wave. */
    default int pack() {
        return 1;
    }

    /** Whether it stands still this tick, neither breaking boards nor hunting. */
    default boolean holds(Enemies.Enemy enemy) {
        return false;
    }

    /** Whether it dealt with the window's remaining {@code boards} itself this tick, instead of breaking one. */
    default boolean smash(Enemies.Enemy enemy, List<Block> boards, int tick) {
        return false;
    }

    /** Whether it moved on its own, so it does not run at the nearest fighter. */
    default boolean hunt(Enemies.Enemy enemy, Player target, int tick, boolean navigate, boolean useAbility) {
        return false;
    }

    /** The damage a fighter's hit from {@code from}, their gun or their grenade's burst, deals to it, to the head or to the body. */
    default double shot(Enemies.Enemy enemy, Player shooter, Vector from, double damage, boolean head) {
        return damage;
    }

    default void struck(Enemies.Enemy enemy, Player player) { }

    default void died(Enemies.Enemy enemy) { }

    default void tick(int tick) { }

    default void clear() { }
}
