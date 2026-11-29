package me.blockcraft.zombies.game;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.util.Vector;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/** Each special kind's {@link Ability}, and where the game's events reach them. */
public final class Abilities {

    private final ZombiesGame game;
    private final Enemies enemies;
    private final Arsonist arsonist;
    private final Pouncer pouncer;
    private final Bosses bosses;
    private final Map<EnemyKind, Ability> byKind = new EnumMap<>(EnemyKind.class);

    Abilities(ZombiesGame game, Enemies enemies) {
        this.game = game;
        this.enemies = enemies;
        var config = game.config().abilities();
        arsonist = new Arsonist(game, config.arsonist());
        pouncer = new Pouncer(game, enemies, config.pouncer());
        byKind.put(EnemyKind.CRAWLER, new Crawler(config.crawler()));
        byKind.put(EnemyKind.SHIELD_BEARER, new ShieldBearer(config.shieldBearer()));
        byKind.put(EnemyKind.FROST, new Frost(game, config.frost()));
        byKind.put(EnemyKind.ARSONIST, arsonist);
        byKind.put(EnemyKind.ELECTRIC, new Electric(game, config.electric()));
        byKind.put(EnemyKind.BREEDER, new Breeder(enemies, config.breeder()));
        byKind.put(EnemyKind.SHADOW, new ShadowWalker(game, config.shadow()));
        byKind.put(EnemyKind.POUNCER, pouncer);
        byKind.put(EnemyKind.RAM, new Ram(game, enemies, config.ram()));
        byKind.put(EnemyKind.SCAVENGER, new Scavenger(game, enemies, config.scavenger()));
        bosses = new Bosses(game, enemies, game.config().bosses());
        game.config().bosses().keySet().forEach(kind -> byKind.put(kind, bosses));
    }

    Ability of(EnemyKind kind) {
        return byKind.getOrDefault(kind, Ability.NONE);
    }

    /** Every ability once, though the bosses share one. */
    void tick(int tick) {
        byKind.values().stream().distinct().forEach(ability -> ability.tick(tick));
    }

    void clear() {
        byKind.values().stream().distinct().forEach(Ability::clear);
    }

    boolean boss(EnemyKind kind) {
        return game.config().bosses().containsKey(kind);
    }

    Bosses bosses() {
        return bosses;
    }

    public void landed(Projectile projectile) {
        arsonist.landed(projectile);
    }

    /** An enemy's attack reached a fighter. */
    public void struck(Entity damager, Player player) {
        var enemy = enemies.enemy(damager);
        if (enemy != null) {
            if (!boss(enemy.kind)) {
                enemies.play(enemy, "attack");
            }
            of(enemy.kind).struck(enemy, player);
        }
    }

    /** Whether a pouncer or a boss holds the player, so they cannot shoot. */
    public boolean pinned(Player player) {
        return hold(player).isPresent();
    }

    /** What tells a held player why they cannot shoot. */
    public Optional<String> hold(Player player) {
        if (pouncer.pinned(player)) {
            return Optional.of("pouncer.pinned");
        }
        return bosses.grips(player) ? Optional.of("boss.grab.held") : Optional.empty();
    }

    /** Pops the first boss orb a shot along {@code direction} meets within {@code reach}; how far along it was. */
    public OptionalDouble intercept(Vector eye, Vector direction, double reach) {
        return bosses.intercept(eye, direction, reach);
    }
}
