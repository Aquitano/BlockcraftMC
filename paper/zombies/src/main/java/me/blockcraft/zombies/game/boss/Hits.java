package me.blockcraft.zombies.game.boss;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * How a boss's blows land: as damage from the boss itself, so the game's armour and hurt rules apply, with a throw
 * along the way out of the zone.
 */
final class Hits {

    private final Mob mob;
    private final BossSpec.Style style;
    private final double damage;

    /** {@code damage} is what a move with a damage share of 1 deals. */
    Hits(Mob mob, BossSpec.Style style, double damage) {
        this.mob = mob;
        this.style = style;
        this.damage = damage;
    }

    World world() {
        return mob.getWorld();
    }

    /** {@code share} of the boss's damage, without a throw. */
    void hurt(Player fighter, double share) {
        if (share > 0) {
            fighter.damage(damage * share, mob);
        }
    }

    /** Hurts {@code fighter} by the move's damage and throws them along {@code away}. */
    void wound(Player fighter, Move move, Vector away) {
        hurt(fighter, move.damage());
        var push = away.clone().setY(0);
        push = push.lengthSquared() == 0 ? Geometry.facing(mob.getBodyYaw()) : push.normalize();
        fighter.setVelocity(push.multiply(move.knockback()).setY(Math.min(0.8, 0.3 + 0.2 * move.knockback())));
    }

    /** Wounds a fighter only the first time this swing reaches them. */
    void once(Swing swing, Player fighter, Vector away) {
        if (swing.struck.add(fighter.getUniqueId())) {
            wound(fighter, swing.move, away);
        }
    }

    void circle(Swing swing, Vector center, double radius, List<Player> fighters) {
        for (var fighter : fighters) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.inCircle(center, radius, feet)) {
                once(swing, fighter, feet.subtract(center));
            }
        }
    }

    void impact(Vector center, double radius) {
        var world = mob.getWorld();
        int count = (int) Math.clamp(radius * radius * 6, 8, 120);
        world.spawnParticle(style.particle(), center.getX(), center.getY() + 0.2, center.getZ(), count, radius / 2, 0.15, radius / 2, 0.02);
        world.spawnParticle(Particle.EXPLOSION, center.getX(), center.getY() + 0.3, center.getZ(), 1);
        sound(center.toLocation(world));
    }

    void sound(Location at) {
        at.getWorld().playSound(at, style.strikeSound(), SoundCategory.HOSTILE, 1.6f, 0.8f);
    }
}
