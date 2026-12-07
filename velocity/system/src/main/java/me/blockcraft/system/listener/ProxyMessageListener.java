package me.blockcraft.system.listener;

import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.system.duel.DuelChallenges;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent.ForwardResult;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.network.PackStatus;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.network.ProxyMessage.FriendsReply;
import me.blockcraft.common.network.ProxyMessageCodec;
import me.blockcraft.system.AfkPlayers;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.StaffButtons;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.friends.FriendManager;
import me.blockcraft.system.network.Incidents;
import me.blockcraft.system.network.ProxyChannel;
import me.blockcraft.system.pack.NetworkPack;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Answers the backends' requests on the Blockcraft channel; the player the message travelled with is the subject. */
public final class ProxyMessageListener {

    private final ProxyServer proxy;
    private final LobbyConnector lobby;
    private final PlayerVisibility visibility;
    private final PlayerChoices choices;
    private final AfkPlayers afk;
    private final FriendManager friends;
    private final TabHeaderListener tabHeader;
    private final Logger logger;
    private final Supplier<Optional<NetworkPack>> pack;
    private final DuelChallenges challenges;
    private final Incidents incidents;

    public ProxyMessageListener(ProxyServer proxy, LobbyConnector lobby, PlayerVisibility visibility, PlayerChoices choices,
                                AfkPlayers afk, FriendManager friends, TabHeaderListener tabHeader, Logger logger, Supplier<Optional<NetworkPack>> pack,
                                DuelChallenges challenges, Incidents incidents) {
        this.proxy = proxy;
        this.challenges = challenges;
        this.incidents = incidents;
        this.lobby = lobby;
        this.visibility = visibility;
        this.choices = choices;
        this.afk = afk;
        this.friends = friends;
        this.tabHeader = tabHeader;
        this.logger = logger;
        this.pack = pack;
        proxy.getChannelRegistrar().register(ProxyChannel.ID);
    }

    @Subscribe
    public EventTask onPluginMessage(PluginMessageEvent event) {
        if (!ProxyChannel.ID.equals(event.getIdentifier())) {
            return null;
        }
        event.setResult(ForwardResult.handled());
        if (!(event.getSource() instanceof ServerConnection connection)) {
            return null;
        }
        var player = connection.getPlayer();
        var message = ProxyMessageCodec.decode(event.getData(), ProxyMessage.ToProxy.class);
        if (message.isEmpty()) {
            logger.warn("Dropped an unreadable message on {} from {}", ProxyMessageCodec.CHANNEL, connection.getServerInfo().getName());
            return null;
        }
        switch (message.get()) {
            case ProxyMessage.DuelRequest request -> challenges.request(player, request.target());
            case ProxyMessage.DuelInvitation invitation -> challenges.invite(player, invitation);
            case ProxyMessage.DuelCancel cancel -> challenges.cancel(player, cancel.ticket());
            case ProxyMessage.PackRequest _ -> pack.get().ifPresentOrElse(networkPack -> networkPack.retry(player),
                    () -> NetworkPack.tell(player, PackStatus.UNAVAILABLE));
            case ProxyMessage.Play play -> lobby.play(player, play.group());
            case ProxyMessage.Wake wake -> lobby.wake(wake.group());
            case ProxyMessage.ReplayPlay replay -> {
                pack.get().ifPresent(networkPack -> networkPack.replay(player, replay.group(), replay.game()));
                lobby.play(player, replay.group());
            }
            case ProxyMessage.ProfileRequest profile -> pack.get().ifPresentOrElse(networkPack ->
                    networkPack.prepareReplay(player, profile.game()).thenAccept(applied ->
                            ProxyChannel.send(player, new ProxyMessage.ProfileReady(profile.token(), applied))),
                    () -> ProxyChannel.send(player, new ProxyMessage.ProfileReady(profile.token(), true)));
            case ProxyMessage.Hub _ -> lobby.send(player);
            case ProxyMessage.Command command -> proxy.getCommandManager().executeAsync(player, command.line());
            case ProxyMessage.NickChange change -> visibility.setNick(player, change.nick());
            // The friend list is a database read, so it leaves the network thread.
            case ProxyMessage.FriendsRequest request -> {
                return EventTask.async(() -> sendFriends(connection, player, request));
            }
            case ProxyMessage.Setting setting -> {
                if (setting.setting() != PlayerSetting.LANGUAGE) {
                    choices.set(player, setting.setting(), setting.value());
                }
            }
            case ProxyMessage.Afk away -> afk.set(player, away.afk());
            case ProxyMessage.Vanish vanish -> {
                visibility.setVanished(player, vanish.vanished());
                tabHeader.refreshAll();
            }
            case ProxyMessage.Announcement announcement -> {
                var serializer = GsonComponentSerializer.gson();
                var german = serializer.deserialize(announcement.noticeJson());
                var english = serializer.deserialize(announcement.englishJson());
                proxy.getAllPlayers().stream().filter(lobby::isOnLobby).forEach(online ->
                        online.sendMessage(choices.language(online) == me.blockcraft.common.message.Language.ENGLISH ? english : german));
            }
            case ProxyMessage.Rematch rematch -> proxy.getPlayer(rematch.opponent())
                    .ifPresent(opponent -> lobby.rematch(player, opponent));
            case ProxyMessage.AnticheatBurst burst -> incidents.report(Incidents.Kind.ANTICHEAT_BURST,
                    connection.getServerInfo().getName(), "check " + burst.check() + " flagged " + burst.players()
                            + " players, likely a false positive");
            case ProxyMessage.StaffNotice staffNotice -> {
                var serializer = GsonComponentSerializer.gson();
                var german = serializer.deserialize(staffNotice.noticeJson());
                var english = serializer.deserialize(staffNotice.englishJson());
                var commands = proxy.getCommandManager();
                for (Player online : proxy.getAllPlayers()) {
                    if (online.hasPermission(staffNotice.permission())) {
                        var notice = choices.language(online) == me.blockcraft.common.message.Language.ENGLISH ? english : german;
                        online.sendMessage(StaffButtons.withoutRefused(notice,
                                command -> commands.hasCommand(command) && !commands.hasCommand(command, online)));
                    }
                }
            }
        }
        return null;
    }

    private void sendFriends(ServerConnection connection, Player player, ProxyMessage.FriendsRequest request) {
        if (!player.hasPermission(SystemPermissions.FRIENDS)) {
            reply(connection, new FriendsReply(request.id(), FriendsReply.Status.FORBIDDEN, List.of(), List.of()));
            return;
        }
        try {
            switch (request.action()) {
                case LIST -> { }
                case ADD -> friends.add(player, request.name());
                case ACCEPT -> friends.accept(player, request.name());
                case DENY -> friends.deny(player, request.name());
            }
            reply(connection, new FriendsReply(request.id(), FriendsReply.Status.OK, friends.entriesFor(player),
                    friends.requestNames(player)));
        } catch (DatabaseException | IllegalArgumentException e) {
            logger.warn("Could not load friends for {}", player.getUsername(), e);
            reply(connection, new FriendsReply(request.id(), FriendsReply.Status.FAILED, List.of(), List.of()));
        }
    }

    private void reply(ServerConnection connection, FriendsReply reply) {
        ProxyChannel.send(connection, reply);
    }
}
