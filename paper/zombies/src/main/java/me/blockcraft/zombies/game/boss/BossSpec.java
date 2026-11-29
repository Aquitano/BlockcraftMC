package me.blockcraft.zombies.game.boss;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.Particle;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * How one boss fights, from {@code bosses.<kind>} in config.yml. With {@code teamHealth} its health and damage ignore
 * the wave, and its health is multiplied by the entry for the team's size. No blow takes more than {@code maxHit} of a
 * fighter's health, whatever the difficulty. After {@code reachTicks} of chasing without a move or a step closer to any
 * fighter it reaches for them from where it is.
 */
public record BossSpec(List<Double> teamHealth, double maxHit, int reachTicks, WeakPoint weakPoint, Stance.Rules stance,
                       Optional<String> stunClip, Footwork.Rules footwork, Aggro.Rules aggro, Reads reads,
                       Optional<Cheese> cheese, Style style, List<Phase> phases, Map<String, Move> moves) {

    public BossSpec {
        teamHealth = List.copyOf(teamHealth);
        phases = List.copyOf(phases);
        moves = Map.copyOf(moves);
    }

    /**
     * A hit on its core, from more than {@code angle} degrees off its facing, deals {@code exposed} times its damage
     * while a move or a stun leaves the core open and {@code broken} times while it lies collapsed.
     */
    public record WeakPoint(double angle, double exposed, double broken) { }

    /**
     * What it reads from its target: one that moved {@code dodge} blocks through a wind-up dodged it. One that started
     * a reload within {@code reloadTicks} and stands within {@code reloadRange} makes the moves whose wind-up is
     * {@code fastTicks} or less {@code reloadWeight} times as likely, at most once every {@code reloadCooldownTicks}.
     */
    public record Reads(double dodge, int reloadTicks, double reloadRange, int reloadCooldownTicks, double reloadWeight,
                        int fastTicks) { }

    /**
     * A fighter in its room that it cannot walk up to for {@code debrisTicks} brings down the {@code debris} move, and
     * after {@code flareTicks} the {@code flare} move.
     */
    public record Cheese(int debrisTicks, int flareTicks, String debris, String flare) { }

    /**
     * A phase begins once the boss's health falls to {@code health} of its full health, and entering it plays the
     * {@code roar} move. Its wind-ups take {@code windup} times as long; {@code delay}, when set, replaces every
     * follow-up's delay; with chance {@code combo} a string that ends gets one more link, the move the boss would pick
     * next. {@code followUps} replaces a move's own follow-ups in this phase, and {@code crack} cracks the floor that far
     * around the boss as the phase begins.
     */
    public record Phase(double health, BossBar.Color bar, double windup, double combo, Optional<Span> delay,
                        Optional<String> roar, Map<String, List<FollowUp>> followUps, double crack) {

        public Phase {
            followUps = Map.copyOf(followUps);
        }
    }

    /**
     * Zones show as dust: an {@code outline} where they reach and a {@code fill} that meets it at the strike. The strike
     * and burning ground show {@code particle}; {@code windupSound} rises in pitch through a wind-up of a move without a
     * sound of its own and {@code strikeSound} lands with the hit.
     */
    public record Style(Color outline, Color fill, Particle particle, String windupSound, String strikeSound) { }

    /** The phase, counted from 1, that a boss at {@code share} of its health fights in. */
    public int phaseAt(double share) {
        int phase = 1;
        for (int index = 1; index < phases.size(); index++) {
            if (share <= phases.get(index).health()) {
                phase = index + 1;
            }
        }
        return phase;
    }

    public Phase phase(int phase) {
        return phases.get(phase - 1);
    }

    /** What may follow {@code move} in {@code phase}: the phase's own list for it, else the move's. */
    public List<FollowUp> followUps(Move move, int phase) {
        return phase(phase).followUps().getOrDefault(move.id(), move.followUps());
    }

    /** What its health is multiplied by for a team of {@code fighters}: the entry for that size, the last for a larger one. */
    public double teamFactor(int fighters) {
        return teamHealth.isEmpty() ? 1 : teamHealth.get(Math.clamp(fighters, 1, teamHealth.size()) - 1);
    }
}
