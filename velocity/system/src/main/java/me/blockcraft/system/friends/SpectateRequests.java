package me.blockcraft.system.friends;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.system.network.ProxyChannel;
import me.blockcraft.system.network.ServerDirectory;

import java.util.UUID;

/**
 * Whom a player came to watch. The connection itself says nothing about the reason, so the jump's own transfer
 * carries the friend until it arrives and then tells the backend there, which is the only moment a game can put the
 * arriving spectator next to them. Velocity resolves an arriving request right after the player is on the server, so
 * an arrival before the jump returns is told as soon as the jump hears it.
 */
public final class SpectateRequests {

    private final ServerDirectory directory;

    public SpectateRequests(ServerDirectory directory) {
        this.directory = directory;
    }

    /** Sends the player to the server their friend is on, to watch the round if one is running there. */
    public ServerDirectory.Outcome jump(Player player, UUID friend, RegisteredServer server) {
        var outcome = directory.join(player, server, ServerDirectory.Access.SEAT);
        if (outcome instanceof ServerDirectory.Sent sent && sent.watching()) {
            sent.arrivals().getFirst().thenAccept(arrived -> {
                if (arrived) {
                    player.getCurrentServer().filter(connection -> connection.getServerInfo().equals(server.getServerInfo()))
                            .ifPresent(connection -> ProxyChannel.send(connection, new ProxyMessage.Spectate(friend)));
                }
            });
        }
        return outcome;
    }
}
