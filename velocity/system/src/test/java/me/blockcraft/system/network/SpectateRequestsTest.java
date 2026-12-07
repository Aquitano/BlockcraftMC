package me.blockcraft.system.network;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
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
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SpectateRequestsTest {

    private final FakeProxy proxy = new FakeProxy();
    private final ServerDirectory directory = new ServerDirectory(proxy.server, "lobby", Duration.ofSeconds(15), counts -> { });
    private final SpectateRequests spectating = new SpectateRequests(directory);

    @Test
    public void aSpectatorWhoArrivesBeforeTheJumpReturnsIsStillToldWhomTheyCameToWatch() {
        runningRounds("quicksg-1");
        var friend = proxy.join("Friend");
        var watcher = proxy.join("Watcher");
        proxy.connect(friend, "quicksg-1");
        var lobby = proxy.connect(watcher, "lobby-1");
        var arrival = new ArrayList<ServerConnection>();
        proxy.duringNextRequest(watcher, () -> {
            arrival.add(proxy.connect(watcher, "quicksg-1"));
            fire(new ServerPostConnectEvent(watcher, lobby.getServer()));
        });

        var outcome = spectating.jump(watcher, friend.getUniqueId(), proxy.register("quicksg-1"));

        assertTrue(outcome instanceof ServerDirectory.Sent sent && sent.watching());
        assertEquals(List.of(new ProxyMessage.Spectate(friend.getUniqueId())), told(arrival.getFirst()));
    }

    @Test
    public void aJumpThatLandsWhileASecondIsRefusedStillPlacesTheSpectatorByItsFriend() {
        runningRounds("quicksg-1", "quicksg-2");
        proxy.holdConnections();
        var first = proxy.join("First");
        var second = proxy.join("Second");
        var watcher = proxy.join("Watcher");
        proxy.connect(first, "quicksg-1");
        proxy.connect(second, "quicksg-2");
        var lobby = proxy.connect(watcher, "lobby-1");
        spectating.jump(watcher, first.getUniqueId(), proxy.register("quicksg-1"));
        var arrival = new ArrayList<ServerConnection>();
        proxy.onNextMessage(watcher, () -> arrival.add(land(watcher, "quicksg-1", lobby)));

        assertEquals(ServerDirectory.Refusal.BUSY, spectating.jump(watcher, second.getUniqueId(), proxy.register("quicksg-2")));

        assertEquals(List.of(new ProxyMessage.Spectate(first.getUniqueId())), told(arrival.getFirst()));
    }

    @Test
    public void aJumpThatFailsWhileASecondIsRefusedLeavesNothingForALaterArrival() {
        runningRounds("quicksg-1", "quicksg-2");
        proxy.holdConnections();
        var first = proxy.join("First");
        var second = proxy.join("Second");
        var watcher = proxy.join("Watcher");
        proxy.connect(first, "quicksg-1");
        proxy.connect(second, "quicksg-2");
        var lobby = proxy.connect(watcher, "lobby-1");
        spectating.jump(watcher, first.getUniqueId(), proxy.register("quicksg-1"));
        proxy.onNextMessage(watcher, () -> proxy.flight(watcher).complete(false));

        assertEquals(ServerDirectory.Refusal.BUSY, spectating.jump(watcher, second.getUniqueId(), proxy.register("quicksg-2")));

        assertTrue(directory.join(watcher, proxy.register("quicksg-1"), ServerDirectory.Access.FREE) instanceof ServerDirectory.Sent);
        assertEquals(List.of(), told(land(watcher, "quicksg-1", lobby)));
    }

    private void runningRounds(String... servers) {
        directory.update(Arrays.stream(servers).map(name -> new ServerRecord(new ServerIdentity(name, "quicksg", "127.0.0.1", 25566),
                new ServerStatus(ServerState.INGAME, 1, 8, 20, 5), 0)).toList());
    }

    /** As Velocity completes a switch: the player is on the server, the post-connect event runs, then the request resolves. */
    private ServerConnection land(Player player, String server, ServerConnection previous) {
        var connection = proxy.connect(player, server);
        fire(new ServerPostConnectEvent(player, previous.getServer()));
        proxy.flight(player).complete(true);
        return connection;
    }

    /** Hands the event to whichever handlers the listener subscribes, as Velocity's event manager does. */
    private void fire(Object event) {
        for (var handler : SpectateRequests.class.getMethods()) {
            if (handler.isAnnotationPresent(Subscribe.class) && handler.getParameterTypes()[0].isInstance(event)) {
                try {
                    handler.invoke(spectating, event);
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            }
        }
    }

    private List<ProxyMessage.ToBackend> told(ServerConnection connection) {
        return proxy.sentTo(connection).stream()
                .map(message -> ProxyMessageCodec.decode(message, ProxyMessage.ToBackend.class).orElseThrow()).toList();
    }
}
