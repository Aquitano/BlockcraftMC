package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerChannelRegisterEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import me.blockcraft.client.protocol.Channels;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.network.ServerDirectory;
import org.slf4j.Logger;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps players without the client mod out of the groups that need it. A modded client registers the mod's channel
 * once it plays on any server, and the channel's name carries the protocol's version, so an outdated mod counts as
 * missing. A login cannot be checked, since no client has registered anything before its first server: a player
 * without a server yet, such as one rejoining their round, is let through.
 */
public final class ClientModGate {

    private static final MinecraftChannelIdentifier MOD = MinecraftChannelIdentifier.from(Channels.STATE);

    private final Set<String> groups;
    private final ServerDirectory directory;
    private final Messages messages;
    private final PlayerChoices choices;
    private final Set<UUID> modded = ConcurrentHashMap.newKeySet();
    private final Logger logger;

    public ClientModGate(Set<String> groups, ServerDirectory directory, Messages messages, PlayerChoices choices, Logger logger) {
        this.groups = Set.copyOf(groups);
        this.directory = directory;
        this.messages = messages;
        this.choices = choices;
        this.logger = logger;
    }

    @Subscribe
    public void onRegister(PlayerChannelRegisterEvent event) {
        if (event.getChannels().contains(MOD) && modded.add(event.getPlayer().getUniqueId())) {
            logger.info("{} plays with the Blockcraft mod", event.getPlayer().getUsername());
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            modded.remove(event.getPlayer().getUniqueId());
        }
    }

    @Subscribe
    public void onPreConnect(ServerPreConnectEvent event) {
        var player = event.getPlayer();
        var target = event.getResult().getServer().orElse(event.getOriginalServer());
        var group = directory.groupOf(target.getServerInfo().getName());
        if (player.getCurrentServer().isPresent() && group.isPresent() && !admits(player, group.get())) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            refuse(player, group.get());
        }
    }

    /** Whether {@code player} may join {@code group}: it needs no mod, or they have it. */
    public boolean admits(Player player, String group) {
        return !groups.contains(group) || modded.contains(player.getUniqueId());
    }

    public void refuse(Player player, String group) {
        var localized = choices.messages(messages, player);
        player.sendMessage(localized.get("client-mod.required", LobbyConnector.gameName(group, localized)));
    }
}
