package me.blockcraft.system.network;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.ServerConnection;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.network.ProxyMessageCodec;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.friends.SpectateRequests;
import org.junit.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SpectateRequestsTest {

    private final FakeProxy proxy = new FakeProxy();

    @Test
    public void aSpectatorWhoArrivesBeforeTheJumpReturnsIsStillToldWhomTheyCameToWatch() {
        var directory = new ServerDirectory(proxy.server, "lobby", Duration.ofSeconds(15), counts -> { });
        directory.update(List.of(new ServerRecord(new ServerIdentity("quicksg-1", "quicksg", "127.0.0.1", 25566),
                new ServerStatus(ServerState.INGAME, 1, 8, 20, 5), 0)));
        var spectating = new SpectateRequests(directory);
        var friend = proxy.join("Friend");
        var watcher = proxy.join("Watcher");
        proxy.connect(friend, "quicksg-1");
        var lobby = proxy.connect(watcher, "lobby-1");
        var arrival = new ArrayList<ServerConnection>();
        proxy.duringNextRequest(watcher, () -> {
            arrival.add(proxy.connect(watcher, "quicksg-1"));
            spectating.onServerPostConnect(new ServerPostConnectEvent(watcher, lobby.getServer()));
        });

        var outcome = spectating.jump(watcher, friend.getUniqueId(), proxy.register("quicksg-1"));

        assertTrue(outcome instanceof ServerDirectory.Sent sent && sent.watching());
        assertEquals(List.of(new ProxyMessage.Spectate(friend.getUniqueId())), proxy.sentTo(arrival.getFirst()).stream()
                .map(message -> ProxyMessageCodec.decode(message, ProxyMessage.ToBackend.class).orElseThrow()).toList());
    }
}
