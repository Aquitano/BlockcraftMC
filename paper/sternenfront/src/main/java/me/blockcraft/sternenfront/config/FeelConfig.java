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
     * {@code zoom} is the share of the view left while aiming; a long rifle leaves {@code scopeZoom} of it and walks at
     * {@code scopedWalk} of the normal pace.
     */
    public record Aim(double zoom, double scopeZoom, double scopedWalk) {

        /**
         * The share of its speed the walk keeps while aiming, which is what narrows a client's view: it draws
         * {@code (speed share + 1) / 2} of its field of view.
         */
        public double speedShare() {
            return 2 * zoom - 1;
        }
    }

    public static FeelConfig from(ConfigurationSection config) {
        var read = BundledDefaults.strict(config);
        double zoom = Math.clamp(read.decimal("aim.zoom"), 0.55, 1);
        return new FeelConfig(
                new KillCam(Math.max(0, read.integer("killcam.ticks")), Math.clamp(read.decimal("killcam.distance"), 1, 16),
                        Math.clamp(read.decimal("killcam.rise"), 0, 8), Math.clamp(read.integer("killcam.drift-ticks"), 1, 59)),
                Math.max(1, read.integer("streaks.orbital-strike")),
                Math.max(1, read.integer("streaks.bots-per-kill")),
                new Aim(zoom, Math.clamp(read.decimal("aim.scope-zoom"), 0.1, 0.45),
                        Math.clamp(read.decimal("aim.scoped-walk"), 0, 1)));
    }
}
