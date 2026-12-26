package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.Difficulty;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.Particle;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * How one boss fights, from {@code bosses.<kind>} in config.yml. With {@code teamHealth} its health and damage ignore
 * the wave and the run's factors, and its health is multiplied by the entry for the team's size. {@code difficulties}
 * presses harder on each difficulty. No blow takes more than {@code maxHit} of a fighter's health, whatever the
 * difficulty. After {@code reachTicks} of chasing without a move or a step closer to any fighter it reaches for them
 * from where it is.
 */
public record BossSpec(List<Double> teamHealth, Map<Difficulty, Pressure> difficulties, double maxHit, int reachTicks,
                       WeakPoint weakPoint, Stance.Rules stance, Optional<String> stunClip, Footwork.Rules footwork,
                       Aggro.Rules aggro, Reads reads, Optional<Cheese> cheese, Style style, List<Phase> phases,
                       Map<String, Move> moves) {

    public BossSpec {
        teamHealth = List.copyOf(teamHealth);
        difficulties = Map.copyOf(difficulties);
        phases = List.copyOf(phases);
        moves = Map.copyOf(moves);
    }

    /**
     * A hit on its core, from more than {@code angle} degrees off its facing, deals {@code exposed} times its damage
     * while a move leaves the core open, {@code stunned} times while it stands stunned against a wall and
     * {@code broken} times while it lies collapsed.
     */
    public record WeakPoint(double angle, double exposed, double stunned, double broken) { }

    /**
     * How hard it presses on one difficulty: {@code health} and {@code damage} multiply its own, {@code windup} every
     * wind-up and {@code pause} its circling between strings and the delays between links.
     */
    public record Pressure(double health, double damage, double windup, double pause) {

        public static final Pressure NONE = new Pressure(1, 1, 1, 1);
    }

    /**
     * What it reads from its target: one that darted {@code dodge} blocks sideways within a few ticks of a wind-up, or
     * sprint-jumped, dodged it. One that started a reload within {@code reloadTicks} and stands within {@code reloadRange}
     * gets one of the attacks whose wind-up is {@code fastTicks} or less at once, at most once every
     * {@code reloadCooldownTicks}.
     */
    public record Reads(double dodge, int reloadTicks, double reloadRange, int reloadCooldownTicks, int fastTicks) { }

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

    public Pressure pressure(Difficulty difficulty) {
        return difficulties.getOrDefault(difficulty, Pressure.NONE);
    }

    /** Its health from its kind's {@code base} by team health: for a team of {@code fighters} on {@code difficulty}. */
    public double health(double base, int fighters, Difficulty difficulty) {
        return base * teamFactor(fighters) * pressure(difficulty).health();
    }
}
