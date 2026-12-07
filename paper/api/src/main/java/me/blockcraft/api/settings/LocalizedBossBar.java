package me.blockcraft.api.settings;

import me.blockcraft.common.message.Language;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.function.Function;

public final class LocalizedBossBar {

    private final EnumMap<Language, BossBar> bars = new EnumMap<>(Language.class);

    public LocalizedBossBar(BossBar.Color color, BossBar.Overlay overlay) {
        for (var language : Language.values()) {
            bars.put(language, BossBar.bossBar(Component.empty(), BossBar.MAX_PROGRESS, color, overlay));
        }
    }

    public void update(float progress, Function<Language, Component> label) {
        bars.forEach((language, bar) -> bar.name(label.apply(language)).progress(progress));
    }

    public void style(BossBar.Color color, BossBar.Overlay overlay) {
        bars.values().forEach(bar -> bar.color(color).overlay(overlay));
    }

    public void show(Player player) {
        show(player, PaperLanguage.of(player));
    }

    public void show(Player player, Language language) {
        bars.forEach((option, bar) -> {
            if (option == language) {
                player.showBossBar(bar);
            } else {
                player.hideBossBar(bar);
            }
        });
    }

    public void showAll() {
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    public boolean shownTo(Player player) {
        for (var language : Language.values()) {
            if (shownTo(player, language)) {
                return true;
            }
        }
        return false;
    }

    public boolean shownTo(Player player, Language language) {
        for (var viewer : bars.get(language).viewers()) {
            if (viewer.equals(player)) {
                return true;
            }
        }
        return false;
    }

    public void hide(Player player) {
        bars.values().forEach(player::hideBossBar);
    }

    public void hideAll() {
        bars.values().forEach(Bukkit.getServer()::hideBossBar);
    }
}
