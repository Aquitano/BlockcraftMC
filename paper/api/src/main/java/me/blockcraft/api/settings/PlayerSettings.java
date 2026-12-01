package me.blockcraft.api.settings;

import me.blockcraft.common.message.Language;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.player.PlayerCache;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.task.JoinRetry;
import me.blockcraft.api.task.SerialTasks;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.operation.NetworkRequest;
import me.blockcraft.common.network.operation.OperationResult;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.settings.PlayerSettingRepository;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * {@link PlayerSettingRepository} cached per online player, so games can read a choice on the main thread
 * mid-fight. The cache fills right after the join event and {@link PlayerSettingsLoadedEvent} announces it;
 * a read before that answers with the default, not with something wrong. Every change is also reported to the
 * proxy, which honours the same choices for private messages, party and friend invites.
 */
public final class PlayerSettings implements Listener {

    private final Plugin plugin;
    private final PlayerSettingRepository repository;
    private final Messages messages;
    private final PlayerCache<PlayerSetting, Optional<String>> cache = new PlayerCache<>(Optional.empty());

    private final SerialTasks<UUID> writes;
    private final Map<UUID, Map<PlayerSetting, Object>> revisions = new HashMap<>();

    public PlayerSettings(Plugin plugin, PlayerSettingRepository repository, Messages messages) {
        this.plugin = plugin;
        this.repository = repository;
        this.messages = messages;
        this.writes = new SerialTasks<>(plugin);
    }

    public Optional<String> get(Player player, PlayerSetting setting) {
        return cache.get(player.getUniqueId(), setting);
    }

    /** Whether an on/off setting is on; a player without a stored row has the setting's default. */
    public boolean enabled(Player player, PlayerSetting setting) {
        return allowed(player, setting) && setting.enabled(get(player, setting));
    }

    /** A toggle guarded by a permission is only the player's to choose, and to be judged on, while they hold it. */
    public static boolean allowed(Player player, PlayerSetting setting) {
        return setting.permission().map(player::hasPermission).orElse(true);
    }

    public CompletableFuture<Boolean> set(Player player, PlayerSetting setting, String value) {
        if (setting == PlayerSetting.LANGUAGE) {
            return Language.parse(value).map(language -> setLanguage(player, language))
                    .orElseGet(() -> CompletableFuture.completedFuture(false));
        }
        if (setting != PlayerSetting.WEAPON_STYLE && get(player, setting).filter(value::equals).isPresent()) {
            return writes.submit(player.getUniqueId(), () -> true);
        }
        return change(player, setting, Optional.of(value));
    }

    public CompletableFuture<Boolean> setLanguage(Player player, Language language) {
        var completion = new CompletableFuture<Boolean>();
        BlockcraftApi.get().operations().submit(player, new NetworkRequest.SetLanguage(language),
                result -> completion.complete(result == OperationResult.APPLIED));
        return completion;
    }

    private CompletableFuture<Boolean> change(Player player, PlayerSetting setting, Optional<String> value) {
        if (setting == PlayerSetting.WEAPON_STYLE) {
            var completion = new CompletableFuture<Boolean>();
            BlockcraftApi.get().operations().submit(player, new NetworkRequest.SetWeaponStyle(value.orElse("")),
                    result -> completion.complete(result == OperationResult.APPLIED));
            return completion;
        }
        var uuid = player.getUniqueId();
        var revision = new Object();
        revisions.computeIfAbsent(uuid, ignored -> new EnumMap<>(PlayerSetting.class)).put(setting, revision);
        var previousValue = get(player, setting);
        var completion = new CompletableFuture<Boolean>();
        apply(player, setting, value);
        writes.submit(uuid, () -> save(uuid, setting, value, previousValue), saved -> {
            if (player.isOnline() && revisions.getOrDefault(uuid, Map.of()).get(setting) == revision && !saved.success()) {
                apply(player, setting, saved.stored());
                player.sendMessage(PaperLanguage.messages(messages, player).get("settings.failed"));
            }
            completion.complete(saved.success());
        }, () -> completion.complete(false));
        return completion;
    }

    private record Saved(boolean success, Optional<String> stored) {
    }

    private Saved save(UUID uuid, PlayerSetting setting, Optional<String> value, Optional<String> previousValue) {
        try {
            if (value.isPresent()) {
                repository.set(uuid, setting, value.get());
            } else {
                repository.clear(uuid, setting);
            }
            return new Saved(true, value);
        } catch (RuntimeException error) {
            plugin.getSLF4JLogger().warn("Could not save setting {} for {}", setting.key(), uuid, error);
            try {
                return new Saved(false, repository.get(uuid, setting));
            } catch (RuntimeException readError) {
                plugin.getSLF4JLogger().warn("Could not reload setting {} for {}", setting.key(), uuid, readError);
                return new Saved(false, previousValue);
            }
        }
    }

    private void apply(Player player, PlayerSetting setting, Optional<String> value) {
        cache.set(player.getUniqueId(), setting, value);
        ProxyMessaging.setting(plugin, player, setting, value.orElse(setting.isToggle()
                ? PlayerSetting.value(setting.enabled(Optional.empty())) : ""));
        new PlayerSettingChangedEvent(player, setting).callEvent();
    }

    /** Flips an on/off setting and answers with the state it now has. */
    public boolean toggle(Player player, PlayerSetting setting) {
        boolean now = !enabled(player, setting);
        set(player, setting, PlayerSetting.value(now));
        return now;
    }

    public CompletableFuture<Boolean> clear(Player player, PlayerSetting setting) {
        if (setting == PlayerSetting.LANGUAGE) {
            return CompletableFuture.completedFuture(false);
        }
        return change(player, setting, Optional.empty());
    }

    /** A change the proxy already stored, so it only refreshes the cache. */
    public void changedOnProxy(Player player, PlayerSetting setting, String value) {
        cache.set(player.getUniqueId(), setting, Optional.of(value).filter(text -> !text.isEmpty()));
        new PlayerSettingChangedEvent(player, setting).callEvent();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        var uuid = player.getUniqueId();
        var session = new EnumMap<PlayerSetting, Object>(PlayerSetting.class);
        revisions.put(uuid, session);
        load(player, session, 0);
    }

    private void load(Player player, Map<PlayerSetting, Object> session, int failures) {
        var uuid = player.getUniqueId();
        writes.submit(uuid, () -> repository.all(uuid), loaded -> {
            if (!player.isOnline() || revisions.get(uuid) != session) {
                return;
            }
            cache.load(uuid, loaded.entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, entry -> Optional.of(entry.getValue()))));
            Bukkit.getPluginManager().callEvent(new PlayerSettingsLoadedEvent(player));
        }, () -> {
            if (player.isOnline() && revisions.get(uuid) == session
                    && !JoinRetry.after(plugin, player, failures, () -> load(player, session, failures + 1))) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("operation.failed"));
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.forget(event.getPlayer().getUniqueId());
        revisions.remove(event.getPlayer().getUniqueId());
    }
}
