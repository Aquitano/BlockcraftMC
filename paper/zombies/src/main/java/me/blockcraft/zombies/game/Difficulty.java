package me.blockcraft.zombies.game;

import org.bukkit.Material;

import java.util.Locale;

public enum Difficulty {
    NORMAL(Material.IRON_SWORD),
    HARD(Material.DIAMOND_SWORD),
    NIGHTMARE(Material.NETHERITE_SWORD);

    private final Material icon;

    Difficulty(Material icon) {
        this.icon = icon;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Material icon() {
        return icon;
    }
}
