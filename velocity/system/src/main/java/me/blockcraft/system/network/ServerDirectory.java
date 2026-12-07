package me.blockcraft.system.network;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.system.LiveSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.Collectors;

/**
 * The live view of {@code bc_servers} as last read by {@link ServerDiscovery}, and the only place a player is sent
 * from. It counts a seat for everyone on the way to a game, so a burst of joins does not overfill an instance whose
 * heartbeat has not caught up yet. Every change in what it counts goes back to {@code bc_servers}, so status signs
 * and the navigator see the seats as well.
 *
 * <p>A <b>transfer</b> is one player's request to move to one server. {@link #book} and {@link #join} are the only
 * ways to start one. Under one lock they decide whether the player may go, count the seat and record the transfer as
 * the one the player has in flight. The call that recorded it then hands that one request to Velocity. So a seat
 * never exists without its request, and no request starts without having asked for its seat.
 *
 * <p>A transfer is in flight from that moment until Velocity resolves its request, because the player arrived, the
 * backend refused or kicked them, or a timeout or an error ended it, or until the player's connection to the proxy
 * ends. Velocity cannot cancel a request it has started, which decides the rest:
 * <ul>
 * <li>A player has at most one transfer in flight. Every further request for them is refused and changes nothing,
 * whichever route it comes from. Velocity refuses it too, but only after its pre-connect event, where two requests
 * can overtake each other.</li>
 * <li>No clock ends a transfer. Its seat counts for as long as its request can still land, which Velocity bounds with
 * its own connect and read timeouts.</li>
 * <li>A transfer that ends gives up the seat it took and nothing else. On arrival the backend already lists the
 * player, so the count does not dip.</li>
 * </ul>
 *
 * <p>A <b>reservation</b> keeps a seat for a party member whose leader was booked into a game. It belongs to the
 * leader's transfer: it is given up at once when that transfer fails, holds while the leader is on the way, and
 * after the leader arrived holds for {@code seatTimeout}, in which the member follows and their own transfer takes
 * the seat over. A reservation never keeps its member from going elsewhere.
 */
public final class ServerDirectory {

    /** What a player who names one particular server needs there. */
    public enum Access {
        /** A free seat; a running round is watched instead, and a full or restarting server stays closed. */
        SEAT,
        /** As {@link #SEAT}, but lobbies and servers outside {@code bc_servers} take everyone, as they always did. */
        FOLLOW,
        /** Staff go even where it is full; the seat they take where one is free keeps a waiting round from overfilling. */
        STAFF,
        /** No seat: a lobby that {@link #balance} chose, or a round that keeps the player's place. */
        FREE
    }

    /** What became of a request to send players somewhere. */
    public sealed interface Outcome {
    }

    /**
     * The players are on their way to {@code server}; {@code arrivals} tells for each of them, in the order they were
     * named, whether they arrived. {@code watching} is true where a running round takes the player as a spectator.
     */
    public record Sent(RegisteredServer server, boolean watching, List<CompletableFuture<Boolean>> arrivals) implements Outcome {
    }

    public enum Refusal implements Outcome {
        /** One of the players is still on their way to a server, and that request goes on untouched. */
        BUSY,
        /** No seat: the server is full, restarting, private or closing, or discovery knows nothing fresh about it. */
        CLOSED,
        /** One of the players already stands on the server that was chosen. */
        THERE
    }

    private enum Admission { SEATED, UNSEATED, WATCHING, CLOSED }

    private static final Duration RECONCILE_INTERVAL = Duration.ofMinutes(1);
    /** Velocity's own line for a second request; it has to come from here, since no second request reaches Velocity. */
    private static final Component ALREADY_CONNECTING = Component.translatable("velocity.error.already-connecting", NamedTextColor.RED);

    /** Transfers are told apart by identity, so one that ends can only end itself. */
    private record Transfer(Player player, RegisteredServer destination, boolean seated, CompletableFuture<Boolean> arrival) {

        String server() {
            return destination.getServerInfo().getName();
        }
    }

    private record Roster(ServerRecord server, Set<UUID> arrived) {
    }

    /** What a decision under the lock leaves to do after it: the requests to start and who hears they are already connecting. */
    private record Decision(Outcome outcome, List<Transfer> launches, List<Player> alreadyConnecting) {

        static Decision refused(Refusal refusal) {
            return new Decision(refusal, List.of(), List.of());
        }
    }

    /** {@code expires} is {@link Instant#MAX} while the leader is on the way. */
    private record Reservation(String server, Transfer leader, Instant expires) {
    }

    private final ProxyServer proxy;
    private final String lobbyGroup;
    private final Duration seatTimeout;
    private final Duration maxSnapshotAge;
    private final InstantSource clock;
    private final Consumer<Map<String, Integer>> publish;
    private final Map<UUID, Transfer> transfers = new HashMap<>();
    private final Map<UUID, Reservation> reservations = new HashMap<>();
    private final Map<String, Set<UUID>> privateDuels = new HashMap<>();
    private final Map<String, Integer> published = new HashMap<>();
    private final Set<String> draining = new HashSet<>();
    private volatile Map<String, ServerRecord> servers = Map.of();
    private Instant reconcileAt = Instant.MIN;
    private volatile Instant snapshotExpires = Instant.MIN;

    /** {@code publish} receives the counts that changed and must not block, since it is called while seats change. */
    public ServerDirectory(ProxyServer proxy, String lobbyGroup, Duration seatTimeout, Consumer<Map<String, Integer>> publish) {
        this(proxy, lobbyGroup, seatTimeout, Duration.ofSeconds(30), InstantSource.system(), publish);
    }

    public ServerDirectory(ProxyServer proxy, String lobbyGroup, Duration seatTimeout, Duration maxSnapshotAge,
                           Consumer<Map<String, Integer>> publish) {
        this(proxy, lobbyGroup, seatTimeout, maxSnapshotAge, InstantSource.system(), publish);
    }

    ServerDirectory(ProxyServer proxy, String lobbyGroup, Duration seatTimeout, InstantSource clock,
                    Consumer<Map<String, Integer>> publish) {
        this(proxy, lobbyGroup, seatTimeout, Duration.ofSeconds(30), clock, publish);
    }

    ServerDirectory(ProxyServer proxy, String lobbyGroup, Duration seatTimeout, Duration maxSnapshotAge, InstantSource clock,
                    Consumer<Map<String, Integer>> publish) {
        this.proxy = proxy;
        this.lobbyGroup = lobbyGroup;
        this.seatTimeout = seatTimeout;
        this.maxSnapshotAge = maxSnapshotAge;
        this.clock = clock;
        this.publish = publish;
    }

    synchronized void update(List<ServerRecord> alive) {
        var previous = servers;
        servers = alive.stream().collect(Collectors.toUnmodifiableMap(ServerRecord::name, Function.identity()));
        var now = clock.instant();
        snapshotExpires = now.plus(maxSnapshotAge);
        if (!now.isBefore(reconcileAt)) {
            published.clear();
            reconcileAt = now.plus(RECONCILE_INTERVAL);
        } else {
            published.keySet().removeIf(name -> !servers.containsKey(name) || !previous.containsKey(name)
                    || !previous.get(name).identity().equals(servers.get(name).identity()));
        }
        expireReservations();
        publishChanges();
    }

    public Optional<ServerRecord> get(String server) {
        return Optional.ofNullable(servers.get(server));
    }

    public Optional<ServerRecord> getForRouting(String server) {
        return fresh() ? get(server) : Optional.empty();
    }

    public Optional<String> groupOf(String server) {
        return get(server).map(ServerRecord::group);
    }

    public boolean isLobby(String server) {
        return groupOf(server).filter(lobbyGroup::equals).isPresent();
    }

    /** Whether a round is running there, which nobody joins but a friend may watch; a lobby is never watched. */
    public boolean isWatchable(String server) {
        return getForRouting(server)
                .map(record -> record.status().state() == ServerState.INGAME && !record.group().equals(lobbyGroup))
                .orElse(false);
    }

    public Set<String> groups() {
        return servers.values().stream().map(ServerRecord::group).collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Sends {@code movers} into a game group together, which fills up one instance before the next: the fullest server
     * with room for all of them and for {@code followers}. Each follower gets a reservation that belongs to the first
     * mover's transfer, wherever they are, so a follower who leaves that server meanwhile keeps their seat.
     */
    public Outcome book(String group, List<Player> movers, Collection<UUID> followers) {
        return carryOut(placeInGroup(group, movers, followers, heading -> groupOf(heading).filter(group::equals).isPresent()));
    }

    /** As {@link #book} without followers, for a caller that retries on its own and says itself that the player waits. */
    public Outcome bookSilently(String group, List<Player> movers) {
        return carryOut(placeInGroup(group, movers, List.of(), _ -> true));
    }

    private synchronized Decision placeInGroup(String group, List<Player> movers, Collection<UUID> followers, Predicate<String> repeats) {
        expireReservations();
        var flying = inFlight(movers);
        if (!flying.isEmpty()) {
            return busy(flying, repeats);
        }
        var fullest = joinable(group).map(this::roster)
                .filter(roster -> hasRoom(roster, movers.size() + followers.size()))
                .max(Comparator.comparingInt(this::occupancy));
        var open = fullest.flatMap(roster -> registered(roster.server()));
        if (open.isEmpty()) {
            return Decision.refused(Refusal.CLOSED);
        }
        var target = open.get();
        if (movers.stream().anyMatch(mover -> isOn(mover, target))) {
            return Decision.refused(Refusal.THERE);
        }
        var booked = movers.stream().map(mover -> depart(mover, target, true)).toList();
        followers.forEach(follower -> reservations.put(follower,
                new Reservation(target.getServerInfo().getName(), booked.getFirst(), Instant.MAX)));
        return new Decision(new Sent(target, false, booked.stream().map(Transfer::arrival).toList()), booked, List.of());
    }

    /** Sends the player to a server they or their party chose by name, such as a friend's or one a JoinMe named. */
    public Outcome join(Player player, RegisteredServer server, Access access) {
        return join(List.of(player), server, access);
    }

    /** As {@link #join}, with {@code beforeLaunch} run on a sent player's answer before the request starts. */
    public Outcome join(Player player, RegisteredServer server, Access access, Consumer<Sent> beforeLaunch) {
        var decision = placeOn(List.of(player), server, access);
        try {
            if (decision.outcome() instanceof Sent sent) {
                beforeLaunch.accept(sent);
            }
        } finally {
            carryOut(decision);
        }
        return decision.outcome();
    }

    /**
     * Sends all of the players or none of them, such as a duel's pair to the arena kept for them. A pair with one of
     * them on the server already is refused, since that one would never arrive there.
     */
    public Outcome join(List<Player> players, RegisteredServer server, Access access) {
        return carryOut(placeOn(players, server, access));
    }

    private synchronized Decision placeOn(List<Player> players, RegisteredServer server, Access access) {
        expireReservations();
        String name = server.getServerInfo().getName();
        var flying = inFlight(players);
        if (!flying.isEmpty()) {
            return busy(flying, name::equals);
        }
        if (players.size() > 1 && players.stream().anyMatch(player -> isOn(player, server))) {
            return Decision.refused(Refusal.THERE);
        }
        var admissions = players.stream().map(player -> admission(player.getUniqueId(), name, access)).toList();
        if (admissions.contains(Admission.CLOSED)) {
            return Decision.refused(Refusal.CLOSED);
        }
        var departed = new ArrayList<Transfer>();
        for (int i = 0; i < players.size(); i++) {
            departed.add(depart(players.get(i), server, admissions.get(i) == Admission.SEATED));
        }
        return new Decision(new Sent(server, admissions.contains(Admission.WATCHING), departed.stream().map(Transfer::arrival).toList()),
                departed, List.of());
    }

    private List<Transfer> inFlight(Collection<Player> players) {
        return players.stream().map(player -> transfers.get(player.getUniqueId())).filter(Objects::nonNull).toList();
    }

    /**
     * Velocity's own line for a second request goes to whoever is headed somewhere else than this request asks for; a
     * request that repeats where they are going anyway needs no answer.
     */
    private static Decision busy(List<Transfer> flying, Predicate<String> repeats) {
        return new Decision(Refusal.BUSY, List.of(), flying.stream().filter(transfer -> !repeats.test(transfer.server()))
                .map(Transfer::player).toList());
    }

    /** Starts the requests and sends the lines a decision left, once the lock is released. */
    private Outcome carryOut(Decision decision) {
        decision.launches().forEach(this::launch);
        publishChanges();
        decision.alreadyConnecting().forEach(player -> player.sendMessage(ALREADY_CONNECTING));
        return decision.outcome();
    }

    private Admission admission(UUID player, String server, Access access) {
        var record = get(server);
        if (record.isEmpty()) {
            return access == Access.SEAT ? Admission.CLOSED : Admission.UNSEATED;
        }
        if (!fresh()) {
            return Admission.CLOSED;
        }
        if (access == Access.FREE || access == Access.FOLLOW && record.get().group().equals(lobbyGroup)) {
            return Admission.UNSEATED;
        }
        var seat = seat(player, record.get());
        return access == Access.STAFF && seat == Admission.CLOSED ? Admission.UNSEATED : seat;
    }

    /** A duel's arena and a reservation already count their player, so neither asks for room a second time. */
    private Admission seat(UUID player, ServerRecord record) {
        var duel = privateDuels.get(record.name());
        if (duel != null && !duel.contains(player) || draining.contains(record.group())) {
            return Admission.CLOSED;
        }
        if (isWatchable(record.name())) {
            return Admission.WATCHING;
        }
        var reserved = reservations.get(player);
        boolean counted = duel != null || reserved != null && reserved.server().equals(record.name());
        boolean open = counted ? record.status().state().acceptsPlayers() : hasRoom(record, 1);
        return open ? Admission.SEATED : Admission.CLOSED;
    }

    /** A request for the server the player stands on never arrives, so it leaves a seat kept for them there alone. */
    private Transfer depart(Player player, RegisteredServer destination, boolean seated) {
        var transfer = new Transfer(player, destination, seated, new CompletableFuture<>());
        transfers.put(player.getUniqueId(), transfer);
        if (!isOn(player, destination)) {
            reservations.computeIfPresent(player.getUniqueId(),
                    (id, reserved) -> reserved.server().equals(transfer.server()) ? null : reserved);
        }
        return transfer;
    }

    /** Velocity reports a failed request to the player itself; one that cannot even be created ends the same way. */
    private void launch(Transfer transfer) {
        CompletableFuture<Boolean> request;
        try {
            request = transfer.player().createConnectionRequest(transfer.destination()).connectWithIndication();
        } catch (RuntimeException failure) {
            request = CompletableFuture.failedFuture(failure);
        }
        request.whenComplete((connected, failure) -> end(transfer, failure == null && connected));
    }

    private void end(Transfer transfer, boolean arrived) {
        try {
            synchronized (this) {
                var id = transfer.player().getUniqueId();
                if (transfers.get(id) != transfer) {
                    return;
                }
                transfers.remove(id);
                if (arrived) {
                    var expires = clock.instant().plus(seatTimeout);
                    reservations.replaceAll((follower, reserved) -> reserved.leader() == transfer
                            ? new Reservation(reserved.server(), transfer, expires) : reserved);
                } else {
                    reservations.values().removeIf(reserved -> reserved.leader() == transfer);
                }
                publishChanges();
            }
        } finally {
            transfer.arrival().complete(arrived);
        }
    }

    /**
     * A refused duplicate login fires this event with the account of the session that stays, so a transfer ends only
     * with the very connection that started it.
     */
    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        var player = event.getPlayer();
        Transfer flying;
        synchronized (this) {
            flying = transfers.get(player.getUniqueId());
            if (LiveSession.endedBy(event, proxy) && reservations.remove(player.getUniqueId()) != null) {
                publishChanges();
            }
        }
        if (flying != null && flying.player() == player) {
            end(flying, false);
        }
    }

    private static boolean isOn(Player player, RegisteredServer server) {
        return player.getCurrentServer().map(connection -> connection.getServer().equals(server)).orElse(false);
    }

    /** Lobbies spread the load: the joinable server with the fewest players. */
    public Optional<RegisteredServer> balance(String group) {
        return balance(group, Set.of());
    }

    public synchronized Optional<RegisteredServer> balance(String group, Set<String> excludedServers) {
        expireReservations();
        return joinable(group).filter(server -> !excludedServers.contains(server.name())).map(this::roster)
                .filter(roster -> hasRoom(roster, 1)).min(Comparator.comparingInt(this::occupancy))
                .flatMap(roster -> registered(roster.server()));
    }

    /** Whether any server of the group has a live heartbeat. */
    public synchronized boolean running(String group) {
        return servers.values().stream().anyMatch(server -> server.group().equals(group));
    }

    /** Whether the group runs and every server of it waits in its lobby with nobody on it and nobody on the way. */
    public synchronized boolean idle(String group) {
        if (!fresh()) {
            return false;
        }
        expireReservations();
        var members = servers.values().stream().filter(server -> server.group().equals(group)).toList();
        return !members.isEmpty() && members.stream()
                .allMatch(server -> server.status().state().acceptsPlayers() && occupancy(server) == 0);
    }

    /**
     * Closes an idle group to everyone before its servers are stopped, in the same lock that seats players, so nobody
     * is sent to a server in the moment it shuts down; false, and nothing closed, if someone took a seat meanwhile.
     */
    public synchronized boolean drainIfIdle(String group) {
        if (!idle(group)) {
            return false;
        }
        draining.add(group);
        return true;
    }

    public synchronized void undrain(String group) {
        draining.remove(group);
    }

    private Stream<ServerRecord> joinable(String group) {
        return servers.values().stream()
                .filter(server -> !privateDuels.containsKey(server.name()))
                .filter(server -> fresh() && server.group().equals(group) && !draining.contains(group));
    }

    /** Keeps an empty server of the group for these players alone, who count there until {@link #releaseDuel}. */
    public synchronized Optional<RegisteredServer> reserveDuel(String group, Set<UUID> players) {
        expireReservations();
        var server = joinable(group).map(this::roster).filter(roster -> occupancy(roster) == 0 && hasRoom(roster, players.size()))
                .findFirst().flatMap(roster -> registered(roster.server()));
        server.ifPresent(target -> {
            privateDuels.put(target.getServerInfo().getName(), Set.copyOf(players));
            publishChanges();
        });
        return server;
    }

    public synchronized void releaseDuel(String server, Set<UUID> players) {
        if (privateDuels.remove(server, players)) {
            publishChanges();
        }
    }

    /** Whether the last read of {@code bc_servers} is recent enough to route by. */
    public boolean fresh() {
        return clock.instant().isBefore(snapshotExpires);
    }

    private boolean hasRoom(ServerRecord server, int players) {
        return hasRoom(roster(server), players);
    }

    private boolean hasRoom(Roster roster, int players) {
        return roster.server().status().state().acceptsPlayers() && occupancy(roster) + players <= roster.server().status().maxPlayers();
    }

    private int occupancy(ServerRecord server) {
        return occupancy(roster(server));
    }

    /**
     * The heartbeat can be seconds old, while the proxy knows exactly whom it connected there. Everyone with a seated
     * transfer, a reservation or a duel on the server counts once, until they show up among those connected. The
     * row's occupancy column is left out, since it is this count as published before.
     */
    private int occupancy(Roster roster) {
        long onTheirWay = expected(roster.server()).stream().filter(player -> !roster.arrived().contains(player)).count();
        return Math.max(roster.server().status().online(), roster.arrived().size()) + (int) onTheirWay;
    }

    /** Velocity's list of who is connected changes under the lock, so each decision reads it once per server. */
    private Roster roster(ServerRecord server) {
        return new Roster(server, registered(server).map(RegisteredServer::getPlayersConnected).orElse(List.of()).stream()
                .map(Player::getUniqueId).collect(Collectors.toUnmodifiableSet()));
    }

    private Set<UUID> expected(ServerRecord server) {
        var expected = new HashSet<>(privateDuels.getOrDefault(server.name(), Set.of()));
        transfers.values().stream().filter(transfer -> transfer.seated() && transfer.server().equals(server.name()))
                .forEach(transfer -> expected.add(transfer.player().getUniqueId()));
        reservations.forEach((player, reserved) -> {
            if (reserved.server().equals(server.name())) {
                expected.add(player);
            }
        });
        return expected;
    }

    private void expireReservations() {
        var now = clock.instant();
        if (reservations.values().removeIf(reserved -> !reserved.expires().isAfter(now))) {
            publishChanges();
        }
    }

    private synchronized void publishChanges() {
        var changed = new HashMap<String, Integer>();
        for (var server : servers.values()) {
            int count = occupancy(server);
            if (!Objects.equals(published.put(server.name(), count), count)) {
                changed.put(server.name(), count);
            }
        }
        published.keySet().retainAll(servers.keySet());
        if (!changed.isEmpty()) {
            publish.accept(Map.copyOf(changed));
        }
    }

    private Optional<RegisteredServer> registered(ServerRecord server) {
        return proxy.getServer(server.name());
    }
}
