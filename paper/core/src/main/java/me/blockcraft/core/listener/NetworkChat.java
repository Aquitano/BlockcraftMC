package me.blockcraft.core.listener;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.moderation.Setting;
import me.blockcraft.common.moderation.SettingsRepository;
import org.bukkit.plugin.Plugin;
import org.slf4j.Logger;

import java.time.Duration;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Global mute and chat slow as the proxy last stored them in {@code bc_settings}, re-read off the chat thread whenever
 * the database announces a change to either, and on a slow timer in case a change went unheard. A failed read keeps
 * the last known values, so a database blip neither lifts a global mute nor stalls chat.
 */
public final class NetworkChat {

    private static final Set<Setting> READ = EnumSet.of(Setting.GLOBAL_MUTE, Setting.CHAT_SLOW);

    private final SettingsRepository settings;
    private final Logger logger;
    private volatile boolean globalMute;
    private volatile Duration slowMode = Duration.ZERO;
    private volatile boolean failing;

    public NetworkChat(SettingsRepository settings, Logger logger) {
        this.settings = settings;
        this.logger = logger;
    }

    public void start(Plugin plugin, Database database, Duration backstop) {
        database.listen("bc_settings", key -> {
            if (plugin.isEnabled() && READ.stream().anyMatch(setting -> setting.key().equals(key))) {
                refresh();
            }
        }, this::refresh);
        long ticks = Math.max(1, backstop.toMillis() / 50);
        plugin.getServer().getScheduler()
                .runTaskTimerAsynchronously(plugin, database.quiet().whileActive(this::refresh), 0L, ticks);
    }

    public boolean globalMute() {
        return globalMute;
    }

    /** The least time between two messages of one player the proxy's /chatslow asks for; zero while it is off. */
    public Duration slowMode() {
        return slowMode;
    }

    /** Synchronized, so a read that started earlier never replaces one that started later. */
    private synchronized void refresh() {
        try {
            var stored = settings.get(READ);
            globalMute = Optional.ofNullable(stored.get(Setting.GLOBAL_MUTE)).map(Boolean::parseBoolean).orElse(false);
            slowMode = Duration.ofSeconds(Optional.ofNullable(stored.get(Setting.CHAT_SLOW)).map(Long::parseLong).orElse(0L));
            failing = false;
        } catch (RuntimeException e) {
            if (!failing) {
                logger.warn("Could not read global mute and chat slow, keeping the last known values", e);
            }
            failing = true;
        }
    }
}
