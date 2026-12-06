package me.blockcraft.lobby.menu;

import me.blockcraft.api.cosmetic.KillEffect;
import me.blockcraft.api.cosmetic.WinEffect;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

final class EffectPreviews {

    private EffectPreviews() {
    }

    static void kill(Player viewer, KillEffect effect) {
        var location = location(viewer);
        switch (effect) {
            case BLOOD -> viewer.spawnParticle(Particle.BLOCK, location, 40, 0.3, 0.5, 0.3,
                    Material.REDSTONE_BLOCK.createBlockData());
            case LIGHTNING -> viewer.spawnParticle(Particle.ELECTRIC_SPARK, location, 40, 0.2, 1.0, 0.2, 0.05);
            case EXPLOSION -> viewer.spawnParticle(Particle.EXPLOSION, location, 1);
            case FLAMES -> viewer.spawnParticle(Particle.FLAME, location, 50, 0.4, 0.6, 0.4, 0.05);
            case HEARTS -> viewer.spawnParticle(Particle.HEART, location, 12, 0.5, 0.5, 0.5);
            case SOUL -> viewer.spawnParticle(Particle.SOUL, location, 30, 0.3, 0.6, 0.3, 0.02);
            case STARDUST -> {
                viewer.spawnParticle(Particle.END_ROD, location, 36, 0.4, 0.7, 0.4, 0.04);
                viewer.spawnParticle(Particle.ENCHANT, location, 24, 0.5, 0.5, 0.5, 0.15);
                viewer.playSound(location, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.6f);
            }
        }
    }

    static void win(Player viewer, WinEffect effect) {
        var location = location(viewer);
        switch (effect) {
            case FIREWORKS -> viewer.spawnParticle(Particle.FIREWORK, location, 70, 0.5, 0.5, 0.5, 0.1);
            case STORM -> viewer.spawnParticle(Particle.ELECTRIC_SPARK, location, 70, 0.8, 1.0, 0.8, 0.05);
            case TOTEM -> viewer.spawnParticle(Particle.TOTEM_OF_UNDYING, location, 100, 0.5, 1.0, 0.5, 0.2);
            case DRAGON -> viewer.spawnParticle(Particle.DRAGON_BREATH, location, 80, 0.7, 0.5, 0.7, 0.05, 1.0f);
            case NOTES -> viewer.spawnParticle(Particle.NOTE, location, 25, 0.8, 0.5, 0.8, 1.0);
            case CONFETTI -> {
                for (var color : new Color[]{Color.RED, Color.YELLOW, Color.AQUA, Color.LIME}) {
                    viewer.spawnParticle(Particle.DUST, location, 18, 0.8, 0.5, 0.8, 0, new Particle.DustOptions(color, 1.2f));
                }
                viewer.playSound(location, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1.3f);
            }
            case AURORA -> {
                var green = new Particle.DustOptions(Color.LIME, 1.4f);
                var purple = new Particle.DustOptions(Color.PURPLE, 1.4f);
                var base = location.clone().subtract(0, 1.2, 0);
                for (int i = 0; i < 32; i++) {
                    double angle = i * Math.PI / 8;
                    viewer.spawnParticle(Particle.DUST, base.clone().add(1.2 * Math.cos(angle), 0.4 + i * 0.07, 1.2 * Math.sin(angle)),
                            2, 0.05, 0.05, 0.05, 0, i % 2 == 0 ? green : purple);
                }
                viewer.spawnParticle(Particle.END_ROD, base.clone().add(0, 2.5, 0), 24, 0.6, 0.3, 0.6, 0.02);
                viewer.playSound(base, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.4f);
            }
        }
    }

    private static Location location(Player viewer) {
        return viewer.getEyeLocation().add(viewer.getEyeLocation().getDirection().multiply(2.5));
    }
}
