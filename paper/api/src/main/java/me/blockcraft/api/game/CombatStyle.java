package me.blockcraft.api.game;

import me.blockcraft.api.config.BundledDefaults;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * How a round fights. Legacy combat brings back 1.8-style attack timing, weapon damage and projectile rules.
 */
public enum CombatStyle {

    /**
     * 1.8: the attack speed sits far above any swing rate, so the cooldown is charged on every click, and the attack
     * damage carries {@link LegacyDamage}'s headroom.
     */
    LEGACY(1024.0, 1.0 + LegacyDamage.HEADROOM),
    MODERN(4.0, 1.0);

    private static final String CONFIG_KEY = "pvp.legacy-combat";

    private final double attackSpeed;
    private final double attackDamage;

    CombatStyle(double attackSpeed, double attackDamage) {
        this.attackSpeed = attackSpeed;
        this.attackDamage = attackDamage;
    }

    public static void registerListeners(Plugin plugin) {
        var plugins = plugin.getServer().getPluginManager();
        plugins.registerEvents(new LegacyBow(), plugin);
        plugins.registerEvents(new LegacyProjectiles(), plugin);
        plugins.registerEvents(new LegacyDamage(), plugin);
        plugins.registerEvents(new LegacyFishing(), plugin);
    }

    public void apply(Player player) {
        var speed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (speed != null) {
            speed.setBaseValue(attackSpeed);
        }
        var damage = player.getAttribute(Attribute.ATTACK_DAMAGE);
        if (damage != null) {
            damage.setBaseValue(attackDamage);
        }
    }

    public static CombatStyle of(Player player) {
        var attribute = player.getAttribute(Attribute.ATTACK_SPEED);
        return attribute != null && attribute.getBaseValue() == LEGACY.attackSpeed ? LEGACY : MODERN;
    }

    public static CombatStyle from(ConfigurationSection config) {
        return BundledDefaults.strict(config).flag(CONFIG_KEY) ? LEGACY : MODERN;
    }
}
