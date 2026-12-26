package me.blockcraft.sternenfront.config;

import me.blockcraft.api.config.BundledDefaults;
import org.bukkit.configuration.ConfigurationSection;

/**
 * How a killed player watches their killer ({@code killcam}), how many kills in one life earn an orbital strike
 * ({@code streaks.orbital-strike}), and how aiming and a long rifle's scope slow the walk and narrow the view
 * ({@code aim}).
 */
public record FeelConfig(KillCam killCam, int orbitalStreak, int botsPerStreakKill, Aim aim) {

    /**
     * The kill cam runs {@code ticks} after the respawn, {@code distance} blocks behind and {@code rise} above the eyes of
     * a killer of a player's height and farther from a bigger one, and drifts to the overview over {@code driftTicks}.
     */
    public record KillCam(int ticks, double distance, double rise, int driftTicks) { }

    /**
     * Aiming leaves {@code zoom} of the view and walks at {@code walk} of the normal pace; a long rifle's scope leaves
     * {@code scopeZoom} and walks at {@code scopedWalk}.
     */
    public record Aim(double zoom, double walk, double scopeZoom, double scopedWalk) { }

    public static FeelConfig from(ConfigurationSection config) {
        var read = BundledDefaults.strict(config);
        return new FeelConfig(
                new KillCam(Math.max(0, read.integer("killcam.ticks")), Math.clamp(read.decimal("killcam.distance"), 1, 16),
                        Math.clamp(read.decimal("killcam.rise"), 0, 8), Math.clamp(read.integer("killcam.drift-ticks"), 1, 59)),
                Math.max(1, read.integer("streaks.orbital-strike")),
                Math.max(1, read.integer("streaks.bots-per-kill")),
                new Aim(Math.clamp(read.decimal("aim.zoom"), 0.1, 1), Math.clamp(read.decimal("aim.walk"), 0, 1),
                        Math.clamp(read.decimal("aim.scope-zoom"), 0.1, 1), Math.clamp(read.decimal("aim.scoped-walk"), 0, 1)));
    }
}
