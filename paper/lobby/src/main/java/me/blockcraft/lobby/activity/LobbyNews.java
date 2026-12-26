package me.blockcraft.lobby.activity;

import me.blockcraft.api.settings.LocalizedBossBar;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A boss bar over the lobby that cycles through the lines of {@code news.lines}, one every {@code seconds}: what is
 * new, what is on this week. The bar empties while a line shows, so the next one does not come as a surprise.
 */
public final class LobbyNews implements Listener, AutoCloseable {

    private static final long TICKS = 10L;

    private final EnumMap<Language, List<Component>> lines = new EnumMap<>(Language.class);
    private final LocalizedBossBar bar;
    private final Plugin plugin;
    private final int ticksPerLine;
    private final BukkitTask task;
    private int line;
    private int shown;

    private LobbyNews(Plugin plugin, Messages messages, BossBar.Color color, int seconds) {
        this.plugin = plugin;
        for (var language : Language.values()) {
            lines.put(language, messages.forLanguage(language).getLines("news.lines"));
        }
        this.ticksPerLine = seconds * 20;
        this.bar = new LocalizedBossBar(color, BossBar.Overlay.PROGRESS);
        bar.update(1.0f, this::current);
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TICKS, TICKS);
        bar.showAll();
    }

    /** The news, or nothing when {@code news.enabled} is off or messages.yml has no lines. */
    public static Optional<LobbyNews> start(Plugin plugin, Messages messages, StrictConfig config) {
        if (!config.flag("enabled") || messages.getLines("news.lines").isEmpty()) {
            return Optional.empty();
        }
        var color = BossBar.Color.NAMES.valueOr(config.text("color").toLowerCase(Locale.ROOT), BossBar.Color.PURPLE);
        int seconds = Math.clamp(config.integer("seconds"), 3, 600);
        return Optional.of(new LobbyNews(plugin, messages, color, seconds));
    }

    private Component current(Language language) {
        var localized = lines.get(language);
        return localized.get(Math.floorMod(line, localized.size()));
    }

    private void tick() {
        shown += (int) TICKS;
        if (shown >= ticksPerLine) {
            shown = 0;
            line++;
        }
        bar.update(Math.clamp(1.0f - (float) shown / ticksPerLine, 0.0f, 1.0f), this::current);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        bar.show(event.getPlayer());
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        bar.show(event.getPlayer());
    }

    @EventHandler
    public void onLanguageChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) {
            bar.show(event.getPlayer());
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                bar.show(event.getPlayer());
            }
        });
    }

    @Override
    public void close() {
        task.cancel();
        bar.hideAll();
    }
}
