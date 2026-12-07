package me.blockcraft.system.network;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.system.LiveSession;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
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
import java.util.stream.Stream;
import java.util.stream.Collectors;

/**
 * The live view of {@code bc_servers} as last read by {@link ServerDiscovery}, and how a group is joined. Players the
 * proxy sends to a game hold a seat there until they arrive, their connection fails or the seat times out, so a burst
 * of joins does not overfill an instance whose heartbeat has not caught up yet. Every change in what it counts goes
 * back to {@code bc_servers}, so status signs and the navigator see the seats as well.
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

    private enum Entry { SEATED, WATCHING, CLOSED }

    private static final Duration RECONCILE_INTERVAL = Duration.ofMinutes(1);

    private record Seat(String server, Instant expires) {
    }

    private final ProxyServer proxy;
    private final String lobbyGroup;
    private final Duration seatTimeout;
    private final Duration maxSnapshotAge;
    private final InstantSource clock;
    private final Consumer<Map<String, Integer>> publish;
    private final Map<UUID, Seat> seats = new HashMap<>();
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
        expireSeats();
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
     * with room for all of them and for {@code followers}, who get a seat each and come after the first mover arrives.
     */
    public Outcome book(String group, List<Player> movers, Collection<UUID> followers) {
        var seated = Stream.concat(movers.stream().map(Player::getUniqueId), followers.stream()).toList();
        var target = fill(group, seated);
        if (target.isEmpty()) {
            return Refusal.CLOSED;
        }
        String server = target.get().getServerInfo().getName();
        if (movers.stream().anyMatch(mover -> isOn(mover, target.get()))) {
            seated.forEach(id -> release(id, server));
            return Refusal.THERE;
        }
        var arrivals = movers.stream().map(mover -> send(mover, target.get())).toList();
        arrivals.getFirst().thenAccept(arrived -> {
            if (!arrived) {
                followers.forEach(id -> release(id, server));
            }
        });
        return new Sent(target.get(), false, arrivals);
    }

    /** Sends the player to a server they or their party chose by name, such as a friend's or one a JoinMe named. */
    public Outcome join(Player player, RegisteredServer server, Access access) {
        String name = server.getServerInfo().getName();
        boolean stale = get(name).isPresent() && getForRouting(name).isEmpty();
        boolean watching = false;
        switch (access) {
            case SEAT -> {
                var entry = enter(player.getUniqueId(), name);
                if (entry == Entry.CLOSED) {
                    return Refusal.CLOSED;
                }
                watching = entry == Entry.WATCHING;
            }
            case FOLLOW -> {
                if (!admit(player.getUniqueId(), name)) {
                    return Refusal.CLOSED;
                }
            }
            case STAFF -> {
                if (stale) {
                    return Refusal.CLOSED;
                }
                enter(player.getUniqueId(), name);
            }
            case FREE -> {
                if (stale) {
                    return Refusal.CLOSED;
                }
            }
        }
        return new Sent(server, watching, List.of(send(player, server)));
    }

    private static boolean isOn(Player player, RegisteredServer server) {
        return player.getCurrentServer().map(connection -> connection.getServer().equals(server)).orElse(false);
    }

    private synchronized Optional<RegisteredServer> fill(String group, Collection<UUID> players) {
        expireSeats();
        var target = joinable(group, players.size()).max(Comparator.comparingInt(this::occupancy)).flatMap(this::registered);
        target.ifPresent(server -> {
            players.forEach(player -> seat(player, server.getServerInfo().getName()));
            publishChanges();
        });
        return target;
    }

    private synchronized Entry enter(UUID player, String server) {
        if (privateDuels.containsKey(server) && !privateDuels.get(server).contains(player)) {
            return Entry.CLOSED;
        }
        var record = get(server);
        if (!fresh() || record.isEmpty() || draining.contains(record.get().group())) {
            return Entry.CLOSED;
        }
        if (isWatchable(server)) {
            return Entry.WATCHING;
        }
        if (privateDuels.getOrDefault(server, Set.of()).contains(player)) {
            if (!record.get().status().state().acceptsPlayers()) return Entry.CLOSED;
            seat(player, server);
            publishChanges();
            return Entry.SEATED;
        }
        expireSeats();
        var held = seats.get(player);
        if (held != null && held.server().equals(server)) {
            return Entry.SEATED;
        }
        if (!hasRoom(record.get(), 1)) {
            return Entry.CLOSED;
        }
        seat(player, server);
        publishChanges();
        return Entry.SEATED;
    }

    private synchronized boolean admit(UUID player, String server) {
        var record = get(server);
        return record.isEmpty() || fresh() && (record.get().group().equals(lobbyGroup) || enter(player, server) != Entry.CLOSED);
    }

    private synchronized void release(UUID player, String server) {
        if (unseat(player, server)) {
            publishChanges();
        }
    }

    private boolean unseat(UUID player, String server) {
        var held = seats.get(player);
        return held != null && held.server().equals(server) && seats.remove(player, held);
    }

    private CompletableFuture<Boolean> send(Player player, RegisteredServer server) {
        String destination = server.getServerInfo().getName();
        if (get(destination).isPresent() && getForRouting(destination).isEmpty()) {
            release(player.getUniqueId(), destination);
            return CompletableFuture.completedFuture(false);
        }
        return player.createConnectionRequest(server).connectWithIndication().handle((connected, error) -> {
            boolean arrived = error == null && connected;
            if (!arrived) {
                release(player.getUniqueId(), server.getServerInfo().getName());
            }
            return arrived;
        });
    }

    /**
     * An arrival turns a seat into a connected player and changes no count, so nothing is published. Only after the
     * switch does the server list the player among its connected ones, so the seat holds until then.
     */
    @Subscribe
    public synchronized void onServerPostConnect(ServerPostConnectEvent event) {
        var player = event.getPlayer();
        player.getCurrentServer().ifPresent(connection -> unseat(player.getUniqueId(), connection.getServerInfo().getName()));
    }

    @Subscribe
    public synchronized void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event) && seats.remove(event.getPlayer().getUniqueId()) != null) {
            publishChanges();
        }
    }

    /** Lobbies spread the load: the joinable server with the fewest players. */
    public Optional<RegisteredServer> balance(String group) {
        return balance(group, Set.of());
    }

    public synchronized Optional<RegisteredServer> balance(String group, Set<String> excludedServers) {
        expireSeats();
        return joinable(group, 1).filter(server -> !excludedServers.contains(server.name()))
                .min(Comparator.comparingInt(this::occupancy)).flatMap(this::registered);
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
        expireSeats();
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

    private Stream<ServerRecord> joinable(String group, int players) {
        return servers.values().stream()
                .filter(server -> !privateDuels.containsKey(server.name()))
                .filter(server -> fresh() && server.group().equals(group) && !draining.contains(group) && hasRoom(server, players));
    }

    public synchronized Optional<RegisteredServer> reserveDuel(String group, Set<UUID> players) {
        expireSeats();
        var server = joinable(group, players.size()).filter(record -> occupancy(record) == 0).findFirst().flatMap(this::registered);
        server.ifPresent(target -> {
            privateDuels.put(target.getServerInfo().getName(), Set.copyOf(players));
            players.forEach(player -> seat(player, target.getServerInfo().getName()));
            publishChanges();
        });
        return server;
    }

    public synchronized void releaseDuel(String server, Set<UUID> players) {
        if (privateDuels.remove(server, players)) {
            players.forEach(player -> unseat(player, server));
            publishChanges();
        }
    }

    private boolean fresh() {
        return clock.instant().isBefore(snapshotExpires);
    }

    private boolean hasRoom(ServerRecord server, int players) {
        return server.status().state().acceptsPlayers() && occupancy(server) + players <= server.status().maxPlayers();
    }

    /**
     * The heartbeat can be seconds old, while the proxy knows exactly whom it connected there; a seat counts until its
     * player shows up among those. The row's occupancy column is left out, since it is this count as published before.
     */
    private int occupancy(ServerRecord server) {
        var arrived = registered(server).map(RegisteredServer::getPlayersConnected).orElse(List.of()).stream()
                .map(Player::getUniqueId).collect(Collectors.toSet());
        var reserved = new HashSet<>(privateDuels.getOrDefault(server.name(), Set.of()));
        seats.entrySet().stream().filter(seat -> seat.getValue().server().equals(server.name()))
                .map(Map.Entry::getKey).forEach(reserved::add);
        long onTheirWay = reserved.stream().filter(player -> !arrived.contains(player)).count();
        return Math.max(server.status().online(), arrived.size()) + (int) onTheirWay;
    }

    private void seat(UUID player, String server) {
        seats.put(player, new Seat(server, clock.instant().plus(seatTimeout)));
    }

    private void expireSeats() {
        var now = clock.instant();
        if (seats.values().removeIf(seat -> !seat.expires().isAfter(now))) {
            publishChanges();
        }
    }

    private void publishChanges() {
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
