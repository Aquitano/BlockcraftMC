package me.blockcraft.zombies.config;

import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.WaveEvent;
import me.blockcraft.zombies.game.WavePlan;

import java.util.EnumMap;
import java.util.Map;

/**
 * How a run departs from the bundled curve, from its difficulty and its situation. {@code health}, {@code damage} and
 * {@code spawnTicks} multiply each wave's plan; {@code specialsEarlier} brings every kind that many waves forward, together no further than the
 * config's {@code waves.max-specials-earlier};
 * {@code eventChance} and {@code events} multiply the chance of a wave event and the weight of each; {@code kinds} adds
 * weight to a kind once it has joined; {@code reserve} multiplies every gun's reserve, {@code dropChance} the power-up
 * chance, {@code gold} the kill gold and {@code coins} the network coins for waves and the win.
 */
public record RunRules(double health, double damage, double spawnTicks, int specialsEarlier, double eventChance,
                       Map<WaveEvent.Kind, Double> events, Map<EnemyKind, Double> kinds, double reserve, double dropChance,
                       double gold, double coins) {

    public static final RunRules NONE = new RunRules(1, 1, 1, 0, 1, Map.of(), Map.of(), 1, 1, 1, 1);

    public RunRules {
        events = Map.copyOf(events);
        kinds = Map.copyOf(kinds);
    }

    /** Both rules at once: the factors multiply, and the earlier waves and the added weights add up. */
    public RunRules and(RunRules other) {
        var allEvents = new EnumMap<WaveEvent.Kind, Double>(WaveEvent.Kind.class);
        for (var kind : WaveEvent.Kind.values()) {
            allEvents.put(kind, eventWeight(kind) * other.eventWeight(kind));
        }
        var allKinds = new EnumMap<EnemyKind, Double>(EnemyKind.class);
        kinds.forEach((kind, weight) -> allKinds.merge(kind, weight, Double::sum));
        other.kinds.forEach((kind, weight) -> allKinds.merge(kind, weight, Double::sum));
        return new RunRules(health * other.health, damage * other.damage, spawnTicks * other.spawnTicks,
                specialsEarlier + other.specialsEarlier, eventChance * other.eventChance, allEvents, allKinds,
                reserve * other.reserve, dropChance * other.dropChance, gold * other.gold, coins * other.coins);
    }

    public double eventWeight(WaveEvent.Kind kind) {
        return events.getOrDefault(kind, 1.0);
    }

    /** Spawns never come faster than {@code minimumSpawnTicks} apart, however hard the run. */
    public WavePlan adjust(WavePlan plan, int minimumSpawnTicks) {
        return new WavePlan(plan.wave(), plan.enemies(), Math.max(minimumSpawnTicks, (int) Math.round(plan.spawnTicks() * spawnTicks)),
                plan.healthMultiplier() * health, plan.damageMultiplier() * damage, plan.boss(), plan.hounds());
    }

    /** Every key may be left out, which keeps the bundled curve for it. */
    static RunRules from(StrictConfig yaml) {
        var events = new EnumMap<WaveEvent.Kind, Double>(WaveEvent.Kind.class);
        if (yaml.has("events")) {
            var section = yaml.section("events");
            for (var kind : WaveEvent.Kind.values()) {
                if (section.has(kind.key())) {
                    events.put(kind, Math.max(0, section.decimal(kind.key())));
                }
            }
        }
        var kinds = new EnumMap<EnemyKind, Double>(EnemyKind.class);
        if (yaml.has("kinds")) {
            var section = yaml.section("kinds");
            for (var kind : EnemyKind.values()) {
                if (kind != EnemyKind.INFERNO && section.has(kind.key())) {
                    kinds.put(kind, Math.max(0, section.decimal(kind.key())));
                }
            }
        }
        return new RunRules(factor(yaml, "health"), factor(yaml, "damage"), factor(yaml, "spawn-ticks"),
                yaml.has("specials-earlier") ? Math.clamp(yaml.integer("specials-earlier"), 0, 10) : 0,
                factor(yaml, "event-chance"), events, kinds, factor(yaml, "reserve"), factor(yaml, "drop-chance"),
                factor(yaml, "gold"), factor(yaml, "coins"));
    }

    private static double factor(StrictConfig yaml, String key) {
        return yaml.has(key) ? Math.clamp(yaml.decimal(key), 0.1, 5) : 1;
    }
}
