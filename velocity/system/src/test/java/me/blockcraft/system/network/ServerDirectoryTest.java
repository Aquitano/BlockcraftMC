package me.blockcraft.system.network;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.network.ServerDirectory.Access;
import me.blockcraft.system.network.ServerDirectory.Refusal;
import me.blockcraft.system.network.ServerDirectory.Sent;
import org.junit.Before;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class ServerDirectoryTest {

    private static final Duration SEAT_TIMEOUT = Duration.ofSeconds(15);

    private final FakeProxy fake = new FakeProxy();
    private final Map<String, Integer> published = new HashMap<>();
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private int players;

    /** A request takes time, so every one stays in flight until the test lands or fails it. */
    @Before
    public void requestsTakeTime() {
        fake.holdConnections();
    }

    @Test
    public void privateDuelsKeepStrangersOutUntilTheirOwnerReleasesTheArena() {
        var directory = directoryOf(game("quicksg-1", 0, 2));
        var duelist = player();
        var duelists = Set.of(duelist.getUniqueId(), UUID.randomUUID());
        assertTrue(directory.reserveDuel("quicksg", duelists).isPresent());
        assertEquals(Refusal.CLOSED, book(directory, player()));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
        assertTrue(directory.join(duelist, server("quicksg-1"), Access.SEAT) instanceof Sent);
        directory.releaseDuel("quicksg-1", Set.of(UUID.randomUUID(), UUID.randomUUID()));
        assertEquals(Refusal.CLOSED, book(directory, player()));
        directory.releaseDuel("quicksg-1", duelists);
        assertEquals(Optional.of("quicksg-1"), booked(directory, player()));
    }

    @Test
    public void ordinaryPollsPublishOnlyChangesAndReconciliationPublishesEveryCount() {
        var first = game("quicksg-1", 0, 8);
        var second = game("quicksg-2", 0, 8);
        var directory = directoryOf(first, second);
        assertEquals(Map.of("quicksg-1", 0, "quicksg-2", 0), published);

        published.clear();
        now = now.plusSeconds(5);
        directory.update(List.of(first, second));
        assertTrue(published.isEmpty());

        var busy = game("quicksg-1", 1, 8);
        directory.update(List.of(busy, second));
        assertEquals(Map.of("quicksg-1", 1), published);

        published.clear();
        now = now.plusSeconds(55);
        directory.update(List.of(busy, second));
        assertEquals(Map.of("quicksg-1", 1, "quicksg-2", 0), published);
    }

    @Test
    public void staleDiscoveryClosesNewAdmissionsUntilAFreshRead() {
        var directory = directoryOf(game("quicksg-1", 0, 8),
                record("playing", "quicksg", ServerState.INGAME));
        assertTrue(directory.getForRouting("playing").isPresent());
        assertEquals(Optional.of("quicksg-1"), booked(directory, player()));
        now = now.plusSeconds(29);
        assertTrue(directory.join(player(), server("quicksg-1"), Access.SEAT) instanceof Sent);

        now = now.plusSeconds(1);
        assertEquals(Refusal.CLOSED, book(directory, player()));
        assertEquals(Optional.empty(), directory.balance("quicksg"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("playing"), Access.SEAT));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.FOLLOW));
        assertFalse(directory.idle("quicksg"));
        assertFalse(directory.drainIfIdle("quicksg"));
        assertEquals(Optional.of("quicksg"), directory.groupOf("playing"));
        assertTrue(directory.get("playing").isPresent());
        assertTrue(directory.getForRouting("playing").isEmpty());

        directory.update(List.of(game("quicksg-1", 0, 8)));
        assertEquals(Optional.of("quicksg-1"), booked(directory, player()));
    }

    @Test
    public void staleEmptyGroupsDoNotDrainAndLobbyIdentityRemainsReadable() {
        var directory = new ServerDirectory(fake.server, "lobby", SEAT_TIMEOUT, Duration.ofSeconds(7),
                () -> now, published::putAll);
        directory.update(List.of(game("quicksg-1", 0, 8), record("lobby-1", "lobby", ServerState.LOBBY)));
        assertTrue(directory.idle("quicksg"));
        assertTrue(directory.join(player(), server("lobby-1"), Access.FOLLOW) instanceof Sent);

        now = now.plusSeconds(7);

        assertFalse(directory.idle("quicksg"));
        assertFalse(directory.drainIfIdle("quicksg"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("lobby-1"), Access.FOLLOW));
        assertEquals(Optional.empty(), directory.balance("lobby"));
        assertTrue(directory.isLobby("lobby-1"));
        assertTrue(directory.running("quicksg"));
    }

    @Test
    public void aStaleDirectoryStartsNoConnectionUntilDiscoveryRecovers() {
        var player = player();
        var directory = directoryOf(game("quicksg-1", 0, 8));
        now = now.plusSeconds(30);

        assertEquals(Refusal.CLOSED, directory.join(player, server("quicksg-1"), Access.FREE));
        assertTrue(fake.requested(player).isEmpty());

        directory.update(List.of(game("quicksg-1", 0, 8)));
        assertTrue(directory.join(player, server("quicksg-1"), Access.FREE) instanceof Sent);
        assertEquals(List.of(server("quicksg-1")), fake.requested(player));
    }

    @Test
    public void continuousGamesSeatPlayersAndOnlyDrainWhenEmpty() {
        var directory = directoryOf(new ServerRecord(new ServerIdentity("ffa", "knockbackffa", "127.0.0.1", 25566),
                new ServerStatus(ServerState.OPEN, 0, 8, 20, 5), 0));

        assertTrue(directory.idle("knockbackffa"));
        assertTrue(directory.join(player(), server("ffa"), Access.SEAT) instanceof Sent);
        assertFalse(directory.isWatchable("ffa"));
        assertFalse(directory.drainIfIdle("knockbackffa"));
    }

    @Test
    public void onlyAGameServerWithARunningRoundIsWatchable() {
        var directory = directoryOf(
                record("quicksg-1", "quicksg", ServerState.INGAME),
                record("quicksg-2", "quicksg", ServerState.LOBBY),
                record("quicksg-3", "quicksg", ServerState.RESTART),
                record("lobby-1", "lobby", ServerState.INGAME));

        assertTrue(directory.isWatchable("quicksg-1"));
        assertFalse(directory.isWatchable("quicksg-2"));
        assertFalse(directory.isWatchable("quicksg-3"));
        assertFalse(directory.isWatchable("lobby-1"));
        assertFalse(directory.isWatchable("unknown"));
    }

    @Test
    public void aRunningRoundIsWatchedRatherThanJoined() {
        var directory = directoryOf(record("quicksg-1", "quicksg", ServerState.INGAME));

        assertTrue(directory.join(player(), server("quicksg-1"), Access.SEAT) instanceof Sent sent && sent.watching());
    }

    @Test
    public void aBurstOfJoinsMovesOnOnceAnInstanceIsFull() {
        var directory = directoryOf(game("quicksg-1", 0, 2), game("quicksg-2", 0, 2));

        String first = booked(directory, player()).orElseThrow();
        assertEquals(Optional.of(first), booked(directory, player()));
        String third = booked(directory, player()).orElseThrow();
        assertNotEquals(first, third);
    }

    @Test
    public void aPartyGoesWhereAllOfItFits() {
        var directory = directoryOf(game("quicksg-1", 6, 8), game("quicksg-2", 2, 8));

        var outcome = directory.book("quicksg", List.of(player()), List.of(UUID.randomUUID(), UUID.randomUUID()));

        assertTrue(outcome instanceof Sent sent && sent.server().equals(server("quicksg-2")));
    }

    @Test
    public void aRefusedRequestFreesItsSeat() {
        var directory = directoryOf(game("quicksg-1", 1, 2));
        var player = player();

        book(directory, player);
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
        fake.flight(player).complete(false);
        assertTrue(directory.join(player(), server("quicksg-1"), Access.SEAT) instanceof Sent);
    }

    @Test
    public void anExpiredSeatIsFreeAgain() {
        var directory = directoryOf(game("quicksg-1", 1, 2));

        book(directory, player());
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
        now = now.plus(SEAT_TIMEOUT);
        assertTrue(directory.join(player(), server("quicksg-1"), Access.SEAT) instanceof Sent);
    }

    @Test
    public void signsHearOfASeatBeforeTheHeartbeatDoes() {
        var directory = directoryOf(game("quicksg-1", 1, 8));
        var player = player();

        book(directory, player);
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        fake.flight(player).complete(false);
        assertEquals(Integer.valueOf(1), published.get("quicksg-1"));
    }

    @Test
    public void aDrainingGroupSeatsNobodyAndOnlyAnIdleOneDrains() {
        var directory = directoryOf(game("quicksg-1", 0, 8));
        var player = player();

        book(directory, player);
        assertFalse(directory.idle("quicksg"));
        assertFalse(directory.drainIfIdle("quicksg"));
        fake.flight(player).complete(false);
        assertTrue(directory.drainIfIdle("quicksg"));
        assertEquals(Refusal.CLOSED, book(directory, player()));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
        directory.undrain("quicksg");
        assertEquals(Optional.of("quicksg-1"), booked(directory, player()));
    }

    /** Nobody is connected through the fake proxy unless a test lands them, so the rows and the seats are all that count. */
    private ServerDirectory directoryOf(ServerRecord... servers) {
        var directory = new ServerDirectory(fake.server, "lobby", SEAT_TIMEOUT, () -> now, published::putAll);
        for (var server : servers) {
            fake.register(server.name());
        }
        directory.update(List.of(servers));
        return directory;
    }

    private Player player() {
        return fake.join("Player" + ++players);
    }

    private RegisteredServer server(String name) {
        return fake.register(name);
    }

    private static ServerDirectory.Outcome book(ServerDirectory directory, Player... movers) {
        return directory.book("quicksg", List.of(movers), List.of());
    }

    private static Optional<String> booked(ServerDirectory directory, Player... movers) {
        return book(directory, movers) instanceof Sent sent
                ? Optional.of(sent.server().getServerInfo().getName()) : Optional.empty();
    }

    private static ServerRecord record(String name, String group, ServerState state) {
        return new ServerRecord(new ServerIdentity(name, group, "127.0.0.1", 25566), new ServerStatus(state, 4, 8, 20, 5), 0);
    }

    private static ServerRecord game(String name, int online, int maxPlayers) {
        return new ServerRecord(new ServerIdentity(name, "quicksg", "127.0.0.1", 25566),
                new ServerStatus(ServerState.LOBBY, online, maxPlayers, 20, 5), 0);
    }
}
