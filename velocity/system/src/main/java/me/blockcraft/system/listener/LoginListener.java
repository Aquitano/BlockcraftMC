package me.blockcraft.system.listener;

import me.blockcraft.system.PlayerChoices;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.ResultedEvent.ComponentResult;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.LoginRepository;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.ProxySettings;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.alt.AddressHasher;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.moderation.PunishmentService;
import me.blockcraft.system.network.ProxyChannel;
import me.blockcraft.system.network.Rejoins;
import me.blockcraft.system.welcome.Anniversaries;
import me.blockcraft.system.welcome.Newcomers;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * The login in two statements. The gate records the hashed address of every authenticated login, refused ones
 * included, so a banned account's attempts still link it to the alt it comes back with, and refuses maintenance, a
 * full network, an active ban and, with {@code alts.block-banned-alts}, an address a banned account used; a database
 * that cannot answer refuses the login. The profile remembers an admitted player and reads what the proxy keeps about
 * them while they are online, which the post-login hands to its owners. Then first-timers are welcomed, a player is
 * congratulated on the anniversary of their first join, and a first-timer's first lobby is told to greet them with
 * the rules.
 */
public final class LoginListener {

    /** After the gate and whatever else may refuse a login, so a refused login spends no join number and no OG thanks. */
    private static final short ADMITTED = -2;

    private final Object plugin;
    private final ProxyServer proxy;
    private final SystemConfig config;
    private final ProxySettings settings;
    private final LoginRepository logins;
    private final AddressHasher hasher;
    private final PunishmentService punishmentService;
    private final LobbyConnector lobby;
    private final Rejoins rejoins;
    private final Newcomers newcomers;
    private final Anniversaries anniversaries;
    private final Messages messages;
    private final PlayerChoices choices;
    private final PlayerVisibility visibility;
    private final IgnoreList ignores;
    private final Logger logger;
    private final Map<Player, LoginRepository.Profile> profiles = new ConcurrentHashMap<>();
    private final Map<Player, Newcomers.Arrival> firstJoins = new ConcurrentHashMap<>();
    private final Set<Player> awaitingWelcome = ConcurrentHashMap.newKeySet();

    public LoginListener(Object plugin, ProxyServer proxy, SystemConfig config, ProxySettings settings, LoginRepository logins,
                         AddressHasher hasher, PunishmentService punishmentService, LobbyConnector lobby, Rejoins rejoins,
                         Newcomers newcomers, Anniversaries anniversaries, Messages messages, Logger logger, PlayerChoices choices,
                         PlayerVisibility visibility, IgnoreList ignores) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.config = config;
        this.settings = settings;
        this.logins = logins;
        this.hasher = hasher;
        this.punishmentService = punishmentService;
        this.lobby = lobby;
        this.rejoins = rejoins;
        this.newcomers = newcomers;
        this.anniversaries = anniversaries;
        this.messages = messages;
        this.choices = choices;
        this.visibility = visibility;
        this.ignores = ignores;
        this.logger = logger;
    }

    private Component loginScreen(String key, TagResolver... tags) {
        var german = messages.getJoined(key, tags);
        var english = messages.forLanguage(Language.ENGLISH).getJoined(key, tags);
        return german.equals(english) ? german : german.append(Component.newline()).append(english);
    }

    @Subscribe
    public EventTask onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        var address = hasher.hash(player.getRemoteAddress().getAddress());
        return EventTask.async(() -> {
            Optional<LoginRepository.Gate> gate;
            try {
                gate = Optional.of(logins.gate(player.getUniqueId(), address, config.alts().retention(), config.playerReadLimit()));
            } catch (RuntimeException e) {
                // Velocity would log the exception and let the login through, ban check included. A row the database
                // returns but the mapping cannot read fails here as well.
                logger.error("Could not check {} against the database, refusing the login", player.getUsername(), e);
                gate = Optional.empty();
            }
            refusal(player, gate).ifPresent(screen -> event.setResult(ComponentResult.denied(screen)));
        });
    }

    private Optional<Component> refusal(Player player, Optional<LoginRepository.Gate> gate) {
        if (settings.maintenance() && !player.hasPermission(SystemPermissions.MAINTENANCE_JOIN)) {
            return Optional.of(loginScreen("login.maintenance"));
        }
        if (proxy.getPlayerCount() >= config.maxPlayers() && !player.hasPermission(SystemPermissions.FULL_JOIN)) {
            return Optional.of(loginScreen("login.full", Formatter.number("max", config.maxPlayers())));
        }
        if (gate.isEmpty()) {
            return Optional.of(loginScreen("login.error"));
        }
        if (gate.get().ban().isPresent()) {
            return Optional.of(punishmentService.banScreen(gate.get().ban().get()));
        }
        if (config.alts().blockBannedAlts() && gate.get().bannedAlt()) {
            logger.info("Refused {}: their address was used by a banned account", player.getUsername());
            return Optional.of(messages.bilingual("alts.blocked", Component.newline()));
        }
        return Optional.empty();
    }

    @Subscribe(priority = ADMITTED)
    public EventTask onAdmittedLogin(LoginEvent event) {
        if (!event.getResult().isAllowed()) {
            return null;
        }
        return EventTask.async(() -> {
            Player player = event.getPlayer();
            try {
                var profile = logins.profile(player.getUniqueId(), player.getUsername());
                profiles.put(player, profile);
                firstJoins.put(player, new Newcomers.Arrival(profile.joinNumber(), profile.ogThanked()));
                if (profile.firstJoin() || profile.settings().containsKey(PlayerSetting.WELCOME)) {
                    awaitingWelcome.add(player);
                }
                if (!profile.firstJoin() && profile.firstSeenVerified()) {
                    anniversaries.arrive(player.getUniqueId(), profile.firstSeen());
                }
            } catch (RuntimeException e) {
                logger.error("Could not record the login of {}, refusing it", player.getUsername(), e);
                event.setResult(ComponentResult.denied(loginScreen("login.error")));
            }
        });
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        Optional.ofNullable(profiles.get(player)).ifPresent(profile -> {
            choices.loaded(player, profile.settings());
            visibility.loaded(player, profile.vanished(), profile.nick());
            ignores.loaded(player, profile.ignored());
        });
        proxy.getScheduler().buildTask(plugin, () -> {
            var arrival = firstJoins.remove(player);
            if (!player.isActive()) {
                return;
            }
            if (arrival != null) {
                newcomers.welcome(player, arrival);
            }
            var localized = choices.messages(messages, player);
            anniversaries.years(player.getUniqueId()).ifPresent(years -> player.sendMessage(years == 1
                    ? localized.get("welcome.anniversary-one")
                    : localized.get("welcome.anniversary", Formatter.number("years", years))));
        }).delay(2, TimeUnit.SECONDS).schedule();
    }

    /**
     * A ban stored after the gate read the account finds nobody online to kick while the login is still unregistered,
     * so the ban is read again once Velocity has registered the player; it waits for this event before the first server.
     */
    @Subscribe
    public EventTask onRegistered(PostLoginEvent event) {
        Player player = event.getPlayer();
        return EventTask.async(() -> {
            Optional<Component> refusal;
            try {
                refusal = punishmentService.activeBan(player.getUniqueId(), config.playerReadLimit()).map(punishmentService::banScreen);
            } catch (DatabaseException e) {
                logger.error("Could not check {} against the database again, refusing the login", player.getUsername(), e);
                refusal = Optional.of(loginScreen("login.error"));
            }
            refusal.ifPresent(player::disconnect);
        });
    }

    /**
     * Discovered servers are not in velocity.toml's {@code try} list, so the first server is chosen here: the one whose
     * running round still keeps the player's place, otherwise a lobby.
     */
    @Subscribe
    public void onChooseInitialServer(PlayerChooseInitialServerEvent event) {
        var profile = profiles.remove(event.getPlayer());
        if (event.getInitialServer().isPresent()) {
            return;
        }
        event.setInitialServer(Optional.ofNullable(profile).flatMap(LoginRepository.Profile::rejoinServer)
                .flatMap(rejoins::running).or(lobby::lobby).orElse(null));
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        var target = player.getCurrentServer().filter(connection -> lobby.isLobby(connection.getServer()));
        if (target.isEmpty() || !awaitingWelcome.remove(player)) {
            return;
        }
        var json = GsonComponentSerializer.gson();
        ProxyChannel.send(target.orElseThrow(), new ProxyMessage.Welcome(json.serialize(messages.getJoined("info.regeln")),
                json.serialize(messages.forLanguage(Language.ENGLISH).getJoined("info.regeln"))));
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        profiles.remove(event.getPlayer());
        firstJoins.remove(event.getPlayer());
        awaitingWelcome.remove(event.getPlayer());
    }
}
