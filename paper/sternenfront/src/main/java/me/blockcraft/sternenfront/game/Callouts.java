package me.blockcraft.sternenfront.game;

import me.blockcraft.api.config.BundledDefaults;
import org.bukkit.configuration.ConfigurationSection;

/** The {@code callouts} section: the short lines that tell players away from a change what happened. */
record Callouts(int bannerTicks) {

    static Callouts from(ConfigurationSection section) {
        var callouts = BundledDefaults.strict(section).section("callouts");
        return new Callouts(Math.clamp(callouts.integer("banner-ticks"), 1, 200));
    }
}
