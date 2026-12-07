package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent.RedirectPlayer;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.LobbyConnector;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * A player kicked from a server lands in a lobby with the reason instead of losing the connection; a lobby that
 * dies hands its players to another lobby of the group, and only a network without a second lobby disconnects them.
 * A failed switch leaves the player where they are, but a login has nowhere to stay, so it tries the next lobby.
 * Every server that turned a player away is skipped until they arrive somewhere, so lobbies that all refuse end the
 * connection instead of passing it back and forth.
 */
public final class KickListener {

    private final LobbyConnector lobby;
    private final Function<Player, Messages> messages;
    private final Map<UUID, Set<String>> refused = new ConcurrentHashMap<>();

    public KickListener(LobbyConnector lobby, Function<Player, Messages> messages) {
        this.lobby = lobby;
        this.messages = messages;
    }

    @Subscribe
    public void onKicked(KickedFromServerEvent event) {
        var player = event.getPlayer();
        if (event.kickedDuringServerConnect() && player.getCurrentServer().isPresent()) {
            return;
        }
        var from = event.getServer();
        var skipped = refused.computeIfAbsent(player.getUniqueId(), _ -> ConcurrentHashMap.newKeySet());
        skipped.add(from.getServerInfo().getName());
        lobby.lobbyExcept(skipped).ifPresent(server -> event.setResult(RedirectPlayer.create(server, notice(event))));
    }

    private Component notice(KickedFromServerEvent event) {
        var localized = messages.apply(event.getPlayer());
        var game = lobby.gameOn(event.getServer(), localized);
        return event.getServerKickReason()
                .filter(reason -> !PlainTextComponentSerializer.plainText().serialize(reason).isBlank())
                .map(reason -> localized.get("kicked-to-lobby", game, Placeholder.component("reason", reason)))
                .orElseGet(() -> localized.get("kicked-to-lobby-no-reason", game));
    }

    @Subscribe
    public void onArrived(ServerPostConnectEvent event) {
        refused.remove(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            refused.remove(event.getPlayer().getUniqueId());
        }
    }
}
