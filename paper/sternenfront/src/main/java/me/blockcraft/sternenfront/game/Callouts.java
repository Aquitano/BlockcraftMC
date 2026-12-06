package me.blockcraft.sternenfront.game;

import me.blockcraft.api.config.BundledDefaults;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;

/** The {@code callouts} section: the short lines that tell players away from a change what happened. */
record Callouts(int bannerTicks, List<Integer> ticketWarnings, List<Integer> timeWarnings, int finalSeconds, float finalVolume,
                float heroVolume, float notchVolume) {

    static Callouts from(ConfigurationSection section) {
        var callouts = BundledDefaults.strict(section).section("callouts");
        return new Callouts(Math.clamp(callouts.integer("banner-ticks"), 1, 200), List.copyOf(callouts.integers("ticket-warnings")),
                List.copyOf(callouts.integers("time-warnings")), Math.max(0, callouts.integer("final-seconds")),
                (float) Math.clamp(callouts.decimal("final-volume"), 0, 1),
                (float) Math.clamp(callouts.decimal("hero-volume"), 0, 1),
                (float) Math.clamp(callouts.decimal("notch-volume"), 0, 1));
    }
}
