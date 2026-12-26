package me.blockcraft.zombies.game;

import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.zombies.game.boss.Move;

import java.util.Map;

/**
 * The movesets every boss fight from now on follows: config.yml's at the start, until /zdebug reloads them. It outlives
 * the rounds, so a reload holds for the next fight whichever round it comes in, and a fight already running keeps its own.
 */
public final class BossBook {

    private Map<EnemyKind, BossSpec> specs;

    public BossBook(Map<EnemyKind, BossSpec> specs) {
        check(specs);
        this.specs = Map.copyOf(specs);
    }

    Map<EnemyKind, BossSpec> specs() {
        return specs;
    }

    /** Every fight from the next on follows {@code fresh}, which keeps the kinds since each round's abilities are made for them. */
    public void reload(Map<EnemyKind, BossSpec> fresh) {
        if (!fresh.keySet().equals(specs.keySet())) {
            throw new IllegalStateException("config.yml: bosses must keep the kinds " + specs.keySet() + " until a restart");
        }
        check(fresh);
        specs = Map.copyOf(fresh);
    }

    /** An orb's item is checked here rather than with the config, since telling items from blocks needs the server's registries. */
    private static void check(Map<EnemyKind, BossSpec> specs) {
        specs.forEach((kind, spec) -> spec.moves().values().forEach(move -> {
            if (move.shape() instanceof Move.Shape.Projectile projectile && !projectile.item().isItem()) {
                throw new IllegalStateException("config.yml: bosses." + kind.key() + ".moves." + move.id() + ".item must be an item, not " + projectile.item());
            }
        }));
    }
}
