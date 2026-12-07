package me.blockcraft.zombies.game.boss;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * How a boss's blows land: as damage from the boss itself, so the game's armour and hurt rules apply, with a throw
 * along the way out of the zone. Only a fighter still in the fight is hit, so a blow that ends the round spares the rest.
 */
final class Hits {

    private final BossHost host;
    private final Mob mob;
    private final BossSpec.Style style;
    private final double damage;
    private final double maxHit;

    /** {@code damage} is what a move with a damage share of 1 deals, and no blow takes more than {@code maxHit} of a fighter's health. */
    Hits(BossHost host, Mob mob, BossSpec.Style style, double damage, double maxHit) {
        this.host = host;
        this.mob = mob;
        this.style = style;
        this.damage = damage;
        this.maxHit = maxHit;
    }

    /** What {@code share} of {@code damage} takes from a fighter of {@code health}: never more than {@code maxHit} of it. */
    static double dealt(double damage, double share, double maxHit, double health) {
        return Math.min(damage * share, maxHit * health);
    }

    World world() {
        return mob.getWorld();
    }

    /** {@code share} of the boss's damage, without a throw. */
    void hurt(Player fighter, double share) {
        var health = fighter.getAttribute(Attribute.MAX_HEALTH);
        if (share > 0 && health != null && host.fighting(fighter)) {
            fighter.damage(dealt(damage, share, maxHit, health.getValue()), mob);
        }
    }

    /** Hurts {@code fighter} by the move's damage and throws them along {@code away}, unless that put them out of the fight. */
    void wound(Player fighter, Move move, Vector away) {
        hurt(fighter, move.damage());
        if (!host.fighting(fighter)) {
            return;
        }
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
