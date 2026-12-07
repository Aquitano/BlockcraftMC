package me.blockcraft.system;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelRegistrar;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.scheduler.Scheduler;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Just enough of the Velocity API for the unit tests: players with a name, id and permissions on a proxy that lists
 * them, backends a player can be connected to, and the messages each side received.
 */
public final class FakeProxy {

    private final Map<UUID, Player> online = new LinkedHashMap<>();
    private final Map<UUID, ServerConnection> connections = new LinkedHashMap<>();
    private final Map<UUID, List<Object>> received = new LinkedHashMap<>();
    private final Map<String, RegisteredServer> servers = new LinkedHashMap<>();
    private final Map<UUID, List<RegisteredServer>> requested = new LinkedHashMap<>();
    private final Map<UUID, CompletableFuture<Boolean>> nextConnections = new LinkedHashMap<>();
    private final Map<UUID, CompletableFuture<Boolean>> flights = new LinkedHashMap<>();
    private final Map<UUID, RuntimeException> brokenRequests = new LinkedHashMap<>();
    private final Map<UUID, Runnable> duringRequests = new LinkedHashMap<>();
    private final Map<UUID, Runnable> onMessages = new LinkedHashMap<>();
    private final Map<String, Runnable> afterRosterReads = new LinkedHashMap<>();
    private boolean holding;
    private final List<Runnable> scheduled = new ArrayList<>();
    private final List<Consumer<Player>> disconnectListeners = new ArrayList<>();

    private final Scheduler scheduler = (Scheduler) Proxy.newProxyInstance(Scheduler.class.getClassLoader(),
            new Class<?>[]{Scheduler.class}, (proxy, method, args) -> switch (method.getName()) {
                case "buildTask" -> Proxy.newProxyInstance(Scheduler.TaskBuilder.class.getClassLoader(),
                        new Class<?>[]{Scheduler.TaskBuilder.class}, (builder, action, values) -> switch (action.getName()) {
                            case "delay" -> builder;
                            case "schedule" -> {
                                scheduled.add((Runnable) args[1]);
                                yield null;
                            }
                            default -> throw new AssertionError(action.getName());
                        });
                default -> throw new AssertionError(method.getName());
            });

    final ChannelRegistrar registrar = (ChannelRegistrar) Proxy.newProxyInstance(ChannelRegistrar.class.getClassLoader(),
            new Class<?>[]{ChannelRegistrar.class}, (proxy, method, args) -> switch (method.getName()) {
                case "register", "unregister" -> null;
                default -> throw new AssertionError(method.getName());
            });

    public final ProxyServer server = (ProxyServer) Proxy.newProxyInstance(ProxyServer.class.getClassLoader(),
            new Class<?>[]{ProxyServer.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getAllPlayers" -> List.copyOf(online.values());
                case "getPlayer" -> args[0] instanceof UUID id ? Optional.ofNullable(online.get(id)) : byName(String.valueOf(args[0]));
                case "getChannelRegistrar" -> registrar;
                case "getServer" -> Optional.ofNullable(servers.get(args[0]));
                case "getScheduler" -> scheduler;
                default -> throw new AssertionError(method.getName());
            });

    public Player join(String name, String... permissions) {
        var id = UUID.randomUUID();
        var granted = Set.of(permissions);
        var player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getUsername", "toString" -> name;
                    case "hasPermission" -> granted.contains(args[0]);
                    case "isActive" -> online.containsKey(id);
                    case "getEffectiveLocale" -> null;
                    case "getCurrentServer" -> Optional.ofNullable(connections.get(id));
                    case "createConnectionRequest" -> request(id, (RegisteredServer) args[0]);
                    case "getAppliedResourcePacks" -> List.of();
                    case "playSound" -> null;
                    case "sendPlayerListHeaderAndFooter" -> received.computeIfAbsent(id, key -> new ArrayList<>()).add(args[0]);
                    case "sendMessage" -> {
                        received.computeIfAbsent(id, key -> new ArrayList<>()).add(args[0]);
                        Optional.ofNullable(onMessages.remove(id)).ifPresent(Runnable::run);
                        yield null;
                    }
                    case "disconnect" -> {
                        received.computeIfAbsent(id, key -> new ArrayList<>()).add(args[0]);
                        online.remove(id);
                        connections.remove(id);
                        disconnectListeners.forEach(listener -> listener.accept((Player) proxy));
                        yield null;
                    }
                    case "hashCode" -> id.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError(method.getName());
                });
        online.put(id, player);
        return player;
    }

    /** Runs on every kick, as the proxy's disconnect handlers would. */
    public void onDisconnect(Consumer<Player> listener) {
        disconnectListeners.add(listener);
    }

    void leave(Player player) {
        online.remove(player.getUniqueId());
        connections.remove(player.getUniqueId());
    }

    /** A backend the proxy knows; it lists whoever is connected to it. */
    public RegisteredServer register(String serverName) {
        var info = new ServerInfo(serverName, new InetSocketAddress("127.0.0.1", 25566));
        return servers.computeIfAbsent(serverName, name -> (RegisteredServer) Proxy.newProxyInstance(
                RegisteredServer.class.getClassLoader(), new Class<?>[]{RegisteredServer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getServerInfo" -> info;
                    case "getPlayersConnected" -> {
                        var connected = List.copyOf(connections.values()).stream()
                                .filter(connection -> connection.getServerInfo().getName().equals(name))
                                .map(ServerConnection::getPlayer).toList();
                        Optional.ofNullable(afterRosterReads.remove(name)).ifPresent(Runnable::run);
                        yield connected;
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> info.hashCode();
                    case "toString" -> name;
                    default -> throw new AssertionError(method.getName());
                }));
    }

    /** Moves the player onto a backend; the connection records every plugin message the proxy sends to that server. */
    public ServerConnection connect(Player player, String serverName) {
        var registered = register(serverName);
        var info = registered.getServerInfo();
        var sent = Collections.synchronizedList(new ArrayList<byte[]>());
        var connection = (ServerConnection) Proxy.newProxyInstance(ServerConnection.class.getClassLoader(),
                new Class<?>[]{ServerConnection.class, Sent.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getPlayer" -> player;
                    case "getServerInfo" -> info;
                    case "getServer" -> registered;
                    case "sendPluginMessage" -> sent.add((byte[]) args[1]);
                    case "sent" -> List.copyOf(sent);
                    case "hashCode" -> info.hashCode();
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError(method.getName());
                });
        connections.put(player.getUniqueId(), connection);
        return connection;
    }

    public List<byte[]> sentTo(ServerConnection connection) {
        return ((Sent) connection).sent();
    }

    public List<Object> received(Player player) {
        return received.getOrDefault(player.getUniqueId(), List.of());
    }

    public List<RegisteredServer> requested(Player player) {
        return requested.getOrDefault(player.getUniqueId(), List.of());
    }

    public void runScheduled() {
        var tasks = List.copyOf(scheduled);
        scheduled.clear();
        tasks.forEach(Runnable::run);
    }

    public CompletableFuture<Boolean> deferNextConnection(Player player) {
        var connection = new CompletableFuture<Boolean>();
        nextConnections.put(player.getUniqueId(), connection);
        return connection;
    }

    /** From now on every connection request stays in flight until the test ends it with {@link #land} or {@link #flight}. */
    public void holdConnections() {
        holding = true;
    }

    /** The player's last connection request, to end it the way the test needs. */
    public CompletableFuture<Boolean> flight(Player player) {
        return flights.get(player.getUniqueId());
    }

    /** The player's request in flight succeeds: the backend lists them, and only then does the request resolve. */
    public void land(Player player) {
        connect(player, requested(player).getLast().getServerInfo().getName());
        flight(player).complete(true);
    }

    /** The player's next connection request throws before any request exists. */
    public void breakNextRequest(Player player, RuntimeException failure) {
        brokenRequests.put(player.getUniqueId(), failure);
    }

    /** Runs inside the player's next connection request, as Velocity may land them before the caller hears back. */
    public void duringNextRequest(Player player, Runnable action) {
        duringRequests.put(player.getUniqueId(), action);
    }

    /** Runs when the player is next sent a chat message, as another thread may act while the proxy answers them. */
    public void onNextMessage(Player player, Runnable action) {
        onMessages.put(player.getUniqueId(), action);
    }

    /** Runs right after the next read of who is connected to the server, as a player may switch in the meantime. */
    public void afterNextRosterRead(String serverName, Runnable action) {
        afterRosterReads.put(serverName, action);
    }

    /** As Velocity does, a player with a request in flight gets every further request refused. */
    private synchronized ConnectionRequestBuilder request(UUID player, RegisteredServer target) {
        var broken = brokenRequests.remove(player);
        if (broken != null) {
            throw broken;
        }
        requested.computeIfAbsent(player, id -> new ArrayList<>()).add(target);
        var flying = flights.get(player);
        CompletableFuture<Boolean> flight;
        if (flying != null && !flying.isDone()) {
            flight = CompletableFuture.completedFuture(false);
        } else {
            flight = Optional.ofNullable(nextConnections.remove(player))
                    .orElseGet(() -> holding ? new CompletableFuture<>() : CompletableFuture.completedFuture(true));
            flights.put(player, flight);
        }
        Optional.ofNullable(duringRequests.remove(player)).ifPresent(Runnable::run);
        return (ConnectionRequestBuilder) Proxy.newProxyInstance(ConnectionRequestBuilder.class.getClassLoader(),
                new Class<?>[]{ConnectionRequestBuilder.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "connectWithIndication" -> flight;
                    default -> throw new AssertionError(method.getName());
                });
    }

    private Optional<Player> byName(String name) {
        return new ArrayList<>(online.values()).stream().filter(player -> player.getUsername().equalsIgnoreCase(name)).findFirst();
    }

    interface Sent {
        List<byte[]> sent();
    }
}
