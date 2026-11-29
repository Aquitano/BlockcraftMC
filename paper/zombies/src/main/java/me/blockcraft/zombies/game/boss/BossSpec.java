package me.blockcraft.zombies.game.boss;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.Particle;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * How one boss fights, from {@code bosses.<kind>} in config.yml. It waits {@code gapTicks} between moves, and after
 * {@code reachTicks} of chasing without a move or a step closer to any fighter it reaches for them from where it is.
 * While a move or a stagger leaves it open, a hit from more than {@code weakAngle} degrees off its facing deals
 * {@code weakMultiplier}.
 */
public record BossSpec(int gapTicks, int reachTicks, double weakAngle, double weakMultiplier, Optional<String> staggerClip,
                       Posture.Rules posture, Style style, List<Phase> phases, Map<String, Move> moves) {

    public BossSpec {
        phases = List.copyOf(phases);
        moves = Map.copyOf(moves);
    }

    /**
     * A phase begins once the boss's health falls to {@code health} of its full health. Its wind-ups take
     * {@code windup} times as long, a second move follows the first at once with chance {@code combo}, and entering it
     * plays the {@code roar} move.
     */
    public record Phase(double health, BossBar.Color bar, double windup, double combo, Optional<String> roar) { }

    /**
     * Zones show as dust: an {@code outline} where they reach and a {@code fill} that meets it at the strike. The strike
     * and burning ground show {@code particle}; {@code windupSound} rises in pitch through each wind-up and
     * {@code strikeSound} lands with the hit.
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
}
