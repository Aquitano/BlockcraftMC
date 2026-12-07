package me.blockcraft.system.friends;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.network.ProxyChannel;
import me.blockcraft.system.network.ServerDirectory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whom a player came to watch. The connection itself says nothing about the reason, so the proxy remembers the
 * friend from the jump until the player arrives on their server and tells the backend there, which is the only
 * moment a game can put the arriving spectator next to them.
 */
public final class SpectateRequests {

    /** {@code watching} completes once the directory decided, which can be after the player arrived. */
    private record Intent(UUID friend, String server, CompletableFuture<Boolean> watching) {
    }

    private final ServerDirectory directory;
    private final Map<UUID, Intent> intents = new ConcurrentHashMap<>();

    public SpectateRequests(ServerDirectory directory) {
        this.directory = directory;
    }

    /**
     * Sends the player to the server their friend is on, to watch the round if one is running there. The intent is
     * recorded before the request starts, since the player can arrive before the directory's answer is back here.
     */
    public ServerDirectory.Outcome jump(Player player, UUID friend, RegisteredServer server) {
        var id = player.getUniqueId();
        var intent = new Intent(friend, server.getServerInfo().getName(), new CompletableFuture<>());
        var earlier = intents.put(id, intent);
        var outcome = directory.join(player, server, ServerDirectory.Access.SEAT);
        if (outcome instanceof ServerDirectory.Sent sent && sent.watching()) {
            sent.arrivals().getFirst().thenAccept(arrived -> {
                if (!arrived) {
                    intents.remove(id, intent);
                }
            });
            intent.watching().complete(true);
        } else {
            if (earlier == null) {
                intents.remove(id, intent);
            } else {
                intents.replace(id, intent, earlier);
            }
            intent.watching().complete(false);
        }
        return outcome;
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        var player = event.getPlayer();
        var intent = intents.remove(player.getUniqueId());
        if (intent == null) {
            return;
        }
        player.getCurrentServer()
                .filter(connection -> connection.getServerInfo().getName().equals(intent.server()))
                .ifPresent(connection -> intent.watching().thenAccept(watching -> {
                    if (watching) {
                        tell(connection, intent.friend());
                    }
                }));
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            intents.remove(event.getPlayer().getUniqueId());
        }
    }

    private static void tell(ServerConnection connection, UUID friend) {
        ProxyChannel.send(connection, new ProxyMessage.Spectate(friend));
    }
}
