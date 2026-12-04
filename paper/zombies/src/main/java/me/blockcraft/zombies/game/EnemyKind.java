package me.blockcraft.zombies.game;

import org.bukkit.entity.EntityType;

import java.util.Locale;
import java.util.Optional;

public enum EnemyKind {
    WALKER(EntityType.ZOMBIE),
    RUNNER(EntityType.ZOMBIE),
    TANK(EntityType.ZOMBIE),
    EXPLODER(EntityType.ZOMBIE),
    TOXIC(EntityType.HUSK),
    HELLHOUND(EntityType.WOLF),
    INFERNO(EntityType.ZOMBIE),
    CRAWLER(EntityType.ZOMBIE),
    SHIELD_BEARER(EntityType.ZOMBIE),
    FROST(EntityType.ZOMBIE),
    ARSONIST(EntityType.ZOMBIE),
    ELECTRIC(EntityType.ZOMBIE),
    BREEDER(EntityType.ZOMBIE),
    SHADOW(EntityType.ZOMBIE),
    POUNCER(EntityType.ZOMBIE, new CreatureBody("sw_acklay", 3.4, 4.4, 4, 1, 1)),
    RAM(EntityType.ZOMBIE, new CreatureBody("sw_reek", 2.3, 2.8, 4, 1.1, 1)),
    SCAVENGER(EntityType.ZOMBIE, new CreatureBody("kit_womp_rat", 0.56, 0.7, 1.4, 0.45, 0.4)),
    /**
     * The zombie beneath is 2.1 wide and 6.8 tall, which the pathfinder rounds to a body 3 blocks square and 7 tall. Silo
     * 7's gate and floor are built for one 4 square and 7 tall; its stairs and tunnels are not, so the boss stays out of
     * them, and most of its rig stays out of the walls.
     */
    EXEMPLAR7(EntityType.ZOMBIE, new CreatureBody("zombies_exemplar7", 3.6, 4.2, 4.5, 1.2, 3.5));

    private final EntityType entity;
    private final CreatureBody body;

    EnemyKind(EntityType entity) {
        this(entity, null);
    }

    EnemyKind(EntityType entity, CreatureBody body) {
        this.entity = entity;
        this.body = body;
    }

    public EntityType entity() {
        return entity;
    }

    Optional<CreatureBody> body() {
        return Optional.ofNullable(body);
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
