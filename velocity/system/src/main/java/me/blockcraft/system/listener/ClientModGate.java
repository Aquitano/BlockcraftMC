package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerChannelRegisterEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import me.blockcraft.client.protocol.Channels;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.network.ServerDirectory;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps players without the client mod out of the groups that need it. A modded client registers the mod's channel
 * once it plays on any server, and the channel's name carries the protocol's version, so an outdated mod counts as
 * missing. A login cannot be checked, since no client has registered anything before its first server: a player
 * without a server yet, such as one rejoining their round, is let through.
 */
public final class ClientModGate {

    private static final MinecraftChannelIdentifier MOD = MinecraftChannelIdentifier.from(Channels.STATE);

    private final Set<String> groups;
    private final Optional<String> downloadUrl;
    private final ServerDirectory directory;
    private final Messages messages;
    private final PlayerChoices choices;
    private final Set<Player> modded = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private final Logger logger;

    public ClientModGate(SystemConfig.ClientMod mod, ServerDirectory directory, Messages messages, PlayerChoices choices, Logger logger) {
        this.groups = mod.groups();
        this.downloadUrl = mod.downloadUrl();
        this.directory = directory;
        this.messages = messages;
        this.choices = choices;
        this.logger = logger;
    }

    @Subscribe
    public void onRegister(PlayerChannelRegisterEvent event) {
        var player = event.getPlayer();
        if (!event.getChannels().contains(MOD) || !modded.add(player)) {
            return;
        }
        if (player.isActive()) {
            logger.info("{} plays with the Blockcraft mod", player.getUsername());
        } else {
            modded.remove(player);
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        modded.remove(event.getPlayer());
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
        return !groups.contains(group) || modded.contains(player);
    }

    public void refuse(Player player, String group) {
        var localized = choices.messages(messages, player);
        var download = downloadUrl
                .map(url -> localized.get("client-mod.download").clickEvent(ClickEvent.openUrl(url)))
                .orElseGet(() -> localized.get("client-mod.no-download"));
        player.sendMessage(localized.getJoined("client-mod.required", LobbyConnector.gameName(group, localized),
                Placeholder.component("download", download)));
    }
}
