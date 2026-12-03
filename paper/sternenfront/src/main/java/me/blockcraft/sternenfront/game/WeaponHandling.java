package me.blockcraft.sternenfront.game;

import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.client.protocol.Handling;
import me.blockcraft.common.config.StrictConfig;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;

/**
 * The {@link Handling} of each blaster, and how damage thins out over the far part of a weapon's range.
 * The {@code combat.handling} section of config.yml, whose {@code blasters} override it per blaster; a blaster without
 * its own takes its profile's.
 */
public record WeaponHandling(Map<Blaster, Handling.Factors> blasters, double falloffFrom, double falloffMinimum) {

    /** How {@code shooter} stands now; {@code scopedTicks} counts how long they have looked through a scope, if they do. */
    public static Handling.Posture posture(Player shooter, boolean aiming, OptionalInt scopedTicks) {
        var input = shooter.getCurrentInput();
        // Player deprecates isOnGround as client-reported; through Entity it is the same call without the warning.
        Entity body = shooter;
        return new Handling.Posture(input.isForward() || input.isBackward() || input.isLeft() || input.isRight(), aiming,
                !body.isOnGround() && !shooter.isInsideVehicle(), scopedTicks);
    }

    /** A blaster in {@code blasters}, or else its profile there, overrides the keys it sets for itself. */
    public static WeaponHandling from(ConfigurationSection section) {
        var handling = BundledDefaults.strict(section);
        var overrides = handling.section("blasters");
        var blasters = new EnumMap<Blaster, Handling.Factors>(Blaster.class);
        for (var blaster : Blaster.values()) {
            var layered = new LinkedHashMap<>(handling.values());
            var key = overrides.has(blaster.key()) ? blaster.key() : blaster.profile().key();
            if (overrides.has(key)) {
                layered.putAll(overrides.section(key).values());
            }
            blasters.put(blaster, factors(new StrictConfig(handling.file(), handling.path(), layered)));
        }
        return new WeaponHandling(Map.copyOf(blasters), Math.clamp(handling.decimal("falloff-from"), 0, 1),
                Math.clamp(handling.decimal("falloff-minimum"), 0, 1));
    }

    private static Handling.Factors factors(StrictConfig section) {
        return new Handling.Factors(Math.max(1, section.decimal("moving")), Math.clamp(section.decimal("aiming"), 0, 1),
                Math.max(1, section.decimal("airborne")), Math.max(0, section.decimal("hot")),
                Math.max(1, section.integer("settle-ticks")), Math.max(0, section.integer("sprint-recovery-ticks")));
    }

    public Handling.Factors factors(Blaster blaster) {
        return blasters.get(blaster);
    }

    public double spread(Blaster blaster, double base, Handling.Posture posture, double heat) {
        return Handling.spread(base, blasters.get(blaster), posture, heat);
    }

    /** Whether a gun whose holder last sprinted at {@code sprintedAt} is still coming up at {@code tick}. */
    public boolean lowered(Blaster blaster, long sprintedAt, long tick) {
        return blasters.get(blaster).lowered(sprintedAt, tick);
    }

    public int sprintRecoveryTicks(Blaster blaster) {
        return blasters.get(blaster).sprintRecoveryTicks();
    }

    public double damage(double base, double travelled, double range) {
        double start = range * falloffFrom;
        if (travelled <= start || range <= start) {
            return base;
        }
        double share = Math.min(1, (travelled - start) / (range - start));
        return base * (1 - share * (1 - falloffMinimum));
    }
}
