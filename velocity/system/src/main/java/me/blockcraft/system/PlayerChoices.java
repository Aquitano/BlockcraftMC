package me.blockcraft.system;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.network.operation.OperationResult;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.settings.PlayerSettingRepository;
import me.blockcraft.system.network.ProxyChannel;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * What a player lets the network do to them. The Paper servers own {@code bc_player_settings} and report every
 * change over the plugin channel; the table is read once at login so a player who never opens a menu is still
 * judged on their stored choices. An unread setting counts as its default, like everywhere else.
 */
public final class PlayerChoices {

    private final PlayerSettingRepository repository;
    private final Logger logger;
    private final Function<UUID, Optional<Player>> online;
    private final Object publication = new Object();
    private final Map<UUID, Map<PlayerSetting, String>> choices = new ConcurrentHashMap<>();

    public PlayerChoices(PlayerSettingRepository repository, Logger logger) {
        this(repository, logger, ignored -> Optional.empty());
    }

    public PlayerChoices(PlayerSettingRepository repository, Logger logger, Function<UUID, Optional<Player>> online) {
        this.repository = repository;
        this.logger = logger;
        this.online = online;
    }

    @Subscribe
    public EventTask onPostLogin(PostLoginEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        return EventTask.async(() -> {
            try {
                var storedChoices = new ConcurrentHashMap<>(repository.all(player));
                synchronized (publication) {
                    if (online.apply(player).filter(current -> current != event.getPlayer()).isEmpty()
                            && event.getPlayer().isActive()) {
                        choices.merge(player, storedChoices, (live, stored) -> {
                            stored.putAll(live);
                            return stored;
                        });
                    }
                }
            } catch (DatabaseException e) {
                logger.warn("Could not read the settings of {}", player, e);
            }
        });
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            var player = event.getPlayer();
            synchronized (publication) {
                if (online.apply(player.getUniqueId()).filter(current -> current != player).isEmpty()) {
                    choices.remove(player.getUniqueId());
                }
            }
        }
    }

    public Language language(Player player) {
        var stored = Optional.ofNullable(choices.get(player.getUniqueId())).map(settings -> settings.get(PlayerSetting.LANGUAGE));
        return Language.resolve(stored, player.getEffectiveLocale());
    }

    public Messages messages(Messages catalog, Player viewer) {
        return catalog.forLanguage(language(viewer));
    }

    public boolean enabled(Player player, PlayerSetting setting) {
        return enabled(player.getUniqueId(), setting);
    }

    /** Reads the table for a player who is not online, so a friend request judges an absent player correctly. */
    public boolean enabled(UUID player, PlayerSetting setting) {
        var cached = choices.get(player);
        return setting.enabled(cached == null
                ? repository.get(player, setting)
                : Optional.ofNullable(cached.get(setting)));
    }

    public boolean enabled(UUID player, PlayerSetting setting, Optional<String> storedValue) {
        var cached = choices.get(player);
        return setting.enabled(cached == null ? storedValue : Optional.ofNullable(cached.get(setting)));
    }

    public void set(Player player, PlayerSetting setting, String value) {
        choices.computeIfAbsent(player.getUniqueId(), ignored -> new ConcurrentHashMap<>()).put(setting, value);
    }

    public OperationResult saveWeaponStyle(Player player, String style) {
        return save(player, PlayerSetting.WEAPON_STYLE, style);
    }

    OperationResult save(Player player, PlayerSetting setting, String value) {
        if (value.isEmpty()) {
            repository.clear(player.getUniqueId(), setting);
        } else {
            repository.set(player.getUniqueId(), setting, value);
        }
        synchronized (publication) {
            online.apply(player.getUniqueId()).or(() -> Optional.of(player)).filter(Player::isActive)
                    .ifPresent(current -> {
                        set(current, setting, value);
                        send(current, setting);
                    });
        }
        return OperationResult.APPLIED;
    }

    @Subscribe
    public void onServerConnected(ServerPostConnectEvent event) {
        var player = event.getPlayer();
        synchronized (publication) {
            for (var setting : List.of(PlayerSetting.LANGUAGE, PlayerSetting.WEAPON_STYLE, PlayerSetting.SKYWARS_KIT,
                    PlayerSetting.ENDERGAMES_KIT, PlayerSetting.QUICKSG_KIT)) {
                send(player, setting);
            }
        }
    }

    private void send(Player player, PlayerSetting setting) {
        Optional.ofNullable(choices.get(player.getUniqueId())).map(stored -> stored.get(setting))
                .ifPresent(value -> ProxyChannel.send(player, new ProxyMessage.Setting(setting, value)));
    }
}
