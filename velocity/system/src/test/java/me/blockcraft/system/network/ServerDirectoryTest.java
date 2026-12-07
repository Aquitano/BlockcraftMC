package me.blockcraft.system.network;

import com.velocitypowered.api.event.connection.DisconnectEvent;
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
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class ServerDirectoryTest {

    private static final Duration SEAT_TIMEOUT = Duration.ofSeconds(15);
    private static final Component ALREADY_CONNECTING = Component.translatable("velocity.error.already-connecting", NamedTextColor.RED);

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
    public void aSeatOutlivesTheSeatTimeoutWhileItsRequestCanStillLand() {
        var waiting = game("quicksg-1", 1, 2);
        var directory = directoryOf(waiting);
        fake.connect(player(), "quicksg-1");
        var slow = player();

        book(directory, slow);
        now = now.plus(SEAT_TIMEOUT).plusSeconds(60);
        directory.update(List.of(waiting));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));

        fake.land(slow);
        directory.update(List.of(waiting));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
    }

    @Test
    public void aSecondRequestWhileTheFirstIsInFlightChangesNothing() {
        var directory = directoryOf(game("quicksg-1", 1, 2), game("quicksg-2", 0, 2));
        var player = player();
        assertTrue(directory.join(player, server("quicksg-1"), Access.SEAT) instanceof Sent);

        assertEquals(Refusal.BUSY, directory.join(player, server("quicksg-1"), Access.SEAT));
        assertTrue(fake.received(player).isEmpty());
        assertEquals(Refusal.BUSY, book(directory, player));
        assertTrue(fake.received(player).isEmpty());
        assertEquals(Refusal.BUSY, directory.join(player, server("quicksg-2"), Access.SEAT));
        assertEquals(Refusal.BUSY, directory.join(player, server("quicksg-2"), Access.FREE));
        assertEquals(List.of(ALREADY_CONNECTING, ALREADY_CONNECTING), fake.received(player));

        assertEquals(List.of(server("quicksg-1")), fake.requested(player));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertEquals(Integer.valueOf(0), published.get("quicksg-2"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));
    }

    @Test
    public void aBookingItsCallerRetriesIsRefusedWithoutTellingThePlayer() {
        var directory = directoryOf(game("quicksg-1", 0, 2), record("lobby-1", "lobby", ServerState.LOBBY));
        var travelling = player();
        var partner = player();
        assertTrue(directory.join(travelling, server("lobby-1"), Access.FREE) instanceof Sent);

        assertEquals(Refusal.BUSY, directory.bookSilently("quicksg", List.of(travelling, partner)));
        assertTrue(fake.received(travelling).isEmpty());
        assertTrue(fake.requested(partner).isEmpty());
    }

    @Test
    public void overlappingRequestsForOnePlayerStartOneConnection() throws Exception {
        var directory = directoryOf(game("quicksg-1", 0, 8), game("quicksg-2", 0, 8));
        var player = player();
        var named = List.of(server("quicksg-1"), server("quicksg-2"));
        var start = new CountDownLatch(1);
        var outcomes = new ArrayList<ServerDirectory.Outcome>();

        try (var executor = Executors.newFixedThreadPool(8)) {
            var requests = new ArrayList<Future<ServerDirectory.Outcome>>();
            for (int request = 0; request < 8; request++) {
                int turn = request;
                requests.add(executor.submit(() -> {
                    start.await();
                    return turn % 2 == 0 ? book(directory, player) : directory.join(player, named.get(turn / 2 % 2), Access.SEAT);
                }));
            }
            start.countDown();
            for (var request : requests) {
                outcomes.add(request.get());
            }
        }

        assertEquals(1, outcomes.stream().filter(Sent.class::isInstance).count());
        assertEquals(7, outcomes.stream().filter(Refusal.BUSY::equals).count());
        assertEquals(1, fake.requested(player).size());
        assertEquals(1, published.get("quicksg-1") + published.get("quicksg-2"));
    }

    @Test
    public void staffGoWhereItIsFullButStillOneRequestAtATime() {
        var directory = directoryOf(game("quicksg-1", 2, 2));
        var staff = player();

        assertTrue(directory.join(staff, server("quicksg-1"), Access.STAFF) instanceof Sent);
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertEquals(Refusal.BUSY, book(directory, staff));
        assertEquals(Refusal.BUSY, directory.join(staff, server("quicksg-1"), Access.STAFF));
        assertEquals(1, fake.requested(staff).size());

        fake.flight(staff).complete(false);
        assertTrue(directory.join(staff, server("quicksg-1"), Access.STAFF) instanceof Sent);
        assertEquals(2, fake.requested(staff).size());
    }

    @Test
    public void aPartyBookingKeepsASeatForAFollowerWhoIsOnTheirWayElsewhere() {
        var directory = directoryOf(game("quicksg-1", 0, 2), game("quicksg-2", 1, 2));
        var leader = player();
        var follower = player();
        assertTrue(directory.join(follower, server("quicksg-2"), Access.SEAT) instanceof Sent);

        var booking = directory.book("quicksg", List.of(leader), List.of(follower.getUniqueId()));

        assertTrue(booking instanceof Sent sent && sent.server().equals(server("quicksg-1")));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertEquals(Integer.valueOf(2), published.get("quicksg-2"));
        assertEquals(Refusal.CLOSED, directory.join(player(), server("quicksg-1"), Access.SEAT));

        fake.flight(follower).complete(false);
        assertEquals(Integer.valueOf(1), published.get("quicksg-2"));
        fake.connect(leader, "quicksg-1");
        assertTrue(directory.join(follower, server("quicksg-1"), Access.FOLLOW) instanceof Sent);
        fake.flight(leader).complete(true);
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        fake.land(follower);
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
    }

    @Test
    public void aFollowerAlreadyOnTheDestinationCountsOnceAndMayLeaveOnTheirOwn() {
        var directory = directoryOf(game("quicksg-1", 1, 3), game("quicksg-2", 0, 3));
        var follower = player();
        fake.connect(follower, "quicksg-1");

        var booking = directory.book("quicksg", List.of(player()), List.of(follower.getUniqueId()));

        assertTrue(booking instanceof Sent sent && sent.server().equals(server("quicksg-1")));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
        assertTrue(directory.join(follower, server("quicksg-2"), Access.SEAT) instanceof Sent);
        assertEquals(List.of(server("quicksg-2")), fake.requested(follower));
    }

    @Test
    public void aFollowerWhoLeavesTheDestinationWhileTheLeaderIsOnTheWayKeepsTheirSeat() {
        var directory = directoryOf(game("quicksg-1", 1, 3));
        var follower = player();
        fake.connect(follower, "quicksg-1");
        directory.book("quicksg", List.of(player()), List.of(follower.getUniqueId()));

        fake.connect(follower, "lobby-1");
        directory.update(List.of(game("quicksg-1", 0, 3)));

        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
    }

    @Test
    public void aFollowerOnTheDestinationWhoAsksForItAgainKeepsTheirSeat() {
        var directory = directoryOf(game("quicksg-1", 1, 3));
        var follower = player();
        fake.connect(follower, "quicksg-1");
        fake.holdConnections();
        directory.book("quicksg", List.of(player()), List.of(follower.getUniqueId()));

        fake.deferNextConnection(follower).complete(false);
        directory.join(follower, server("quicksg-1"), Access.SEAT);
        fake.connect(follower, "lobby-1");
        directory.update(List.of(game("quicksg-1", 0, 3)));

        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
    }

    @Test
    public void aSeatKeptForAFollowerLastsWhileTheLeaderIsOnTheWayAndTheSeatTimeoutAfterTheyLand() {
        var empty = game("quicksg-1", 0, 8);
        var directory = directoryOf(empty);
        var leader = player();
        directory.book("quicksg", List.of(leader), List.of(UUID.randomUUID()));

        now = now.plus(SEAT_TIMEOUT).plusSeconds(60);
        directory.update(List.of(empty));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));

        fake.land(leader);
        now = now.plus(SEAT_TIMEOUT).minusSeconds(1);
        directory.update(List.of(empty));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));

        now = now.plusSeconds(1);
        directory.update(List.of(empty));
        assertEquals(Integer.valueOf(1), published.get("quicksg-1"));
    }

    @Test
    public void aPairIsSeatedTogetherAndAFailureFreesOnlyItsOwnSeat() {
        var directory = directoryOf(game("quicksg-1", 0, 2), game("quicksg-2", 0, 2));
        var first = player();
        var second = player();

        var pairing = (Sent) book(directory, first, second);
        String arena = pairing.server().getServerInfo().getName();
        assertEquals(List.of(pairing.server()), fake.requested(first));
        assertEquals(List.of(pairing.server()), fake.requested(second));
        assertEquals(Integer.valueOf(2), published.get(arena));

        var stranger = player();
        assertEquals(Refusal.BUSY, book(directory, stranger, second));
        assertTrue(fake.requested(stranger).isEmpty());
        assertEquals(2, published.get("quicksg-1") + published.get("quicksg-2"));

        fake.flight(first).complete(false);
        assertEquals(List.of(false), pairing.arrivals().stream().filter(CompletableFuture::isDone).map(CompletableFuture::join).toList());
        assertEquals(Integer.valueOf(1), published.get(arena));
        fake.land(second);
        assertEquals(Integer.valueOf(1), published.get(arena));
        assertTrue(pairing.arrivals().getLast().join());
    }

    @Test
    public void aGroupWithAMemberAlreadyOnTheServerIsRefusedAsAWhole() {
        var directory = directoryOf(game("quicksg-1", 0, 2));
        var there = player();
        var coming = player();
        fake.connect(there, "quicksg-1");

        assertEquals(Refusal.THERE, directory.join(List.of(coming, there), server("quicksg-1"), Access.SEAT));
        assertTrue(fake.requested(coming).isEmpty());
        assertTrue(fake.requested(there).isEmpty());
    }

    @Test
    public void everyWayARequestEndsWithoutArrivalFreesItsSeatAndLetsThePlayerTryAgain() {
        var directory = directoryOf(game("quicksg-1", 1, 2));
        fake.connect(player(), "quicksg-1");
        var player = player();
        var endings = new LinkedHashMap<String, Runnable>();
        endings.put("refused by the backend, or kicked while configuring", () -> fake.flight(player).complete(false));
        endings.put("connect or read timeout", () -> fake.flight(player).completeExceptionally(new IOException("timed out")));
        endings.put("the player left the proxy mid-connect",
                () -> directory.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN)));

        endings.forEach((ending, end) -> {
            var attempt = (Sent) book(directory, player);
            assertEquals(ending, Integer.valueOf(2), published.get("quicksg-1"));
            end.run();
            assertEquals(ending, Integer.valueOf(1), published.get("quicksg-1"));
            assertEquals(ending, Boolean.FALSE, attempt.arrivals().getFirst().getNow(null));
            fake.flight(player).complete(false);
        });

        assertEquals(Optional.of("quicksg-1"), booked(directory, player));
        fake.land(player);
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
    }

    @Test
    public void aRefusedDuplicateLoginLeavesTheSeatOfTheSessionOnItsWay() {
        var directory = directoryOf(game("quicksg-1", 0, 2));
        var player = player();
        var duplicate = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (twin, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> player.getUniqueId();
                    case "hashCode" -> player.getUniqueId().hashCode();
                    case "equals" -> twin == args[0];
                    default -> throw new AssertionError(method.getName());
                });
        book(directory, player);

        directory.onDisconnect(new DisconnectEvent(duplicate, DisconnectEvent.LoginStatus.PRE_SERVER_JOIN));

        assertEquals(Integer.valueOf(1), published.get("quicksg-1"));
        assertEquals(Refusal.BUSY, book(directory, player));
    }

    @Test
    public void aRequestThatCannotStartFreesEverythingItsBookingTook() {
        var directory = directoryOf(game("quicksg-1", 0, 8));
        var leader = player();
        fake.breakNextRequest(leader, new IllegalStateException("no connection"));

        var booking = directory.book("quicksg", List.of(leader), List.of(UUID.randomUUID()));

        assertTrue(booking instanceof Sent sent && Boolean.FALSE.equals(sent.arrivals().getFirst().getNow(null)));
        assertEquals(Integer.valueOf(0), published.get("quicksg-1"));
        assertEquals(Optional.of("quicksg-1"), booked(directory, leader));
        assertEquals(Integer.valueOf(1), published.get("quicksg-1"));
    }

    @Test
    public void aLeaderWhoseRequestFailsGivesUpTheSeatsKeptForTheirFollowers() {
        var directory = directoryOf(game("quicksg-1", 0, 8));
        var leader = player();
        directory.book("quicksg", List.of(leader), List.of(UUID.randomUUID(), UUID.randomUUID()));
        assertEquals(Integer.valueOf(3), published.get("quicksg-1"));

        fake.flight(leader).complete(false);

        assertEquals(Integer.valueOf(0), published.get("quicksg-1"));
    }

    @Test
    public void aServerThatVanishesFromDiscoveryIsClosedAndCountsFromItsRowAgainWhenItReturns() {
        var waiting = game("quicksg-1", 1, 2);
        var directory = directoryOf(waiting);
        var player = player();
        book(directory, player);

        directory.update(List.of());
        var latecomer = player();
        assertEquals(Refusal.CLOSED, directory.join(latecomer, server("quicksg-1"), Access.SEAT));
        assertEquals(Refusal.CLOSED, book(directory, latecomer));
        assertTrue(fake.requested(latecomer).isEmpty());
        fake.flight(player).completeExceptionally(new IOException("connection refused"));

        directory.update(List.of(waiting));
        assertEquals(Integer.valueOf(1), published.get("quicksg-1"));
        assertEquals(Optional.of("quicksg-1"), booked(directory, player));
        assertEquals(Integer.valueOf(2), published.get("quicksg-1"));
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
