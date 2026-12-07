package me.blockcraft.system.network;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.PingOptions;
import com.velocitypowered.api.proxy.server.ServerInfo;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.db.QuietMode;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerRepository;
import org.slf4j.Logger;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Mirrors {@code bc_servers} into the proxy's server list: backends appear when their heartbeat does and vanish
 * when it goes stale. A quiet server stopped its heartbeat, so a status ping, which needs no database, confirms it
 * every {@code staleSeconds} instead; it is trusted until a ping to its current address goes unanswered. A reply
 * from an address it left does not count for the server that replaced it. Servers listed in velocity.toml are left
 * alone. A server that stops cleanly, as after every round and when the waker puts it to sleep, deletes its row on the
 * way down, so one that vanishes with its row still there crashed, was killed or lost the database, and is recorded as
 * an incident. After a failed read, {@link OutageHold} keeps servers whose heartbeat could not be written in the
 * meantime.
 */
public final class ServerDiscovery implements Runnable {

    private static final PingOptions QUIET_PING = PingOptions.builder().timeout(Duration.ofSeconds(5)).build();
    private static final PingOptions WAKE_PING = PingOptions.builder().timeout(Duration.ofSeconds(3)).build();

    private final ProxyServer proxy;
    private final QuietMode quiet;
    private final ServerRepository servers;
    private final ServerDirectory directory;
    private final LobbyAlert lobbyAlert;
    private final LagAlert lagAlert;
    private final Incidents incidents;
    private final int staleSeconds;
    private final Runnable afterPoll;
    private final Logger logger;
    private final OutageHold hold;
    private final Map<String, ServerInfo> registered = new HashMap<>();
    private final Set<String> warnedUnreadable = new HashSet<>();
    private final Map<ServerInfo, Instant> pinged = new HashMap<>();
    private final Set<ServerInfo> unanswered = ConcurrentHashMap.newKeySet();
    private final Map<ServerInfo, Object> latestPing = new ConcurrentHashMap<>();
    private volatile boolean wakePending;

    /** {@code afterPoll} runs once the directory holds a fresh read, as on-demand servers need it to decide. */
    public ServerDiscovery(ProxyServer proxy, QuietMode quiet, ServerRepository servers, ServerDirectory directory,
                           LobbyAlert lobbyAlert, LagAlert lagAlert, Incidents incidents, int staleSeconds,
                           Runnable afterPoll, Logger logger) {
        this.proxy = proxy;
        this.quiet = quiet;
        this.servers = servers;
        this.directory = directory;
        this.lobbyAlert = lobbyAlert;
        this.lagAlert = lagAlert;
        this.incidents = incidents;
        this.staleSeconds = staleSeconds;
        this.afterPoll = afterPoll;
        this.logger = logger;
        this.hold = new OutageHold(Duration.ofSeconds(staleSeconds), InstantSource.system());
    }

    @Override
    public void run() {
        discover(false);
    }

    private synchronized void discover(boolean awaitFreshPings) {
        boolean await = awaitFreshPings || wakePending;
        List<ServerRecord> alive;
        List<ServerRecord> listing;
        var unreadable = new HashSet<String>();
        try {
            var read = servers.alive(staleSeconds, unreadable::add);
            alive = answering(read, await);
            warnUnreadable(unreadable);
            var silent = read.stream().filter(server -> !alive.contains(server)).map(ServerRecord::name);
            var notHeld = Stream.concat(unreadable.stream(), silent).collect(Collectors.toSet());
            listing = hold.list(alive, notHeld, () -> servers.all().stream()
                    .map(entry -> entry.server().name()).collect(Collectors.toSet()));
        } catch (DatabaseException e) {
            hold.readFailed();
            logger.warn("Could not read bc_servers, keeping the current server list", e);
            return;
        }
        var listed = listing.stream().map(ServerRecord::name).collect(Collectors.toSet());
        var gone = new ArrayList<String>();
        registered.keySet().removeIf(name -> {
            if (listed.contains(name) || unreadable.contains(name)) {
                return false;
            }
            proxy.unregisterServer(registered.get(name));
            logger.info("Unregistered {}", name);
            gone.add(name);
            return true;
        });
        recordUnclean(gone);
        alive.forEach(server -> register(server.identity()));
        directory.update(listing);
        if (await) {
            wakePending = false;
        }
        lobbyAlert.check();
        lagAlert.check(alive.stream().filter(server -> !server.quiet()).toList());
        afterPoll.run();
    }

    /**
     * The first login after a quiet spell wakes the proxy and waits for a read, since the last one is too old to route
     * by, so the player lands in the lobby on the first try. Only a login that passed authentication wakes it, so
     * strangers trying to log in cannot keep the database awake. A second read covers a first one that timed out while
     * Neon resumed the compute. Waking also restarts the notification listener, whose resync reads the table too, so
     * whichever read comes first after a wake waits for fresh pings of the quiet servers.
     */
    @Subscribe
    public EventTask onLogin(LoginEvent event) {
        if (quiet.quiet()) {
            wakePending = true;
        }
        quiet.observe(true, Instant.now());
        return EventTask.async(() -> {
            for (int attempt = 0; attempt < 2 && (wakePending || !directory.fresh()); attempt++) {
                discover(true);
            }
        });
    }

    private List<ServerRecord> answering(List<ServerRecord> alive, boolean awaitFreshPings) {
        var quiet = alive.stream().filter(ServerRecord::quiet).map(server -> info(server.identity()))
                .collect(Collectors.toSet());
        pinged.keySet().retainAll(quiet);
        latestPing.keySet().retainAll(quiet);
        unanswered.retainAll(quiet);
        var now = Instant.now();
        var pings = new ArrayList<CompletableFuture<Void>>();
        for (var server : quiet) {
            var last = pinged.get(server);
            if (awaitFreshPings || last == null || !now.isBefore(last.plusSeconds(staleSeconds))) {
                pinged.put(server, now);
                pings.add(ping(server, awaitFreshPings ? WAKE_PING : QUIET_PING));
            }
        }
        if (awaitFreshPings) {
            pings.forEach(CompletableFuture::join);
        }
        return alive.stream().filter(server -> !server.quiet() || !unanswered.contains(info(server.identity())))
                .toList();
    }

    /** Only the newest ping to a server decides, so a slow older one cannot overwrite the answer a wake waited for. */
    private CompletableFuture<Void> ping(ServerInfo server, PingOptions options) {
        var attempt = new Object();
        latestPing.put(server, attempt);
        return proxy.createRawRegisteredServer(server).ping(options)
                .orTimeout(options.getTimeout(), TimeUnit.MILLISECONDS)
                .handle((reply, failure) -> {
                    latestPing.computeIfPresent(server, (ignored, newest) -> {
                        if (newest == attempt) {
                            if (failure == null) {
                                unanswered.remove(server);
                            } else {
                                unanswered.add(server);
                            }
                        }
                        return newest;
                    });
                    return null;
                });
    }

    private void recordUnclean(List<String> gone) {
        if (gone.isEmpty()) {
            return;
        }
        try {
            servers.all().stream().filter(entry -> gone.contains(entry.server().name())).forEach(entry ->
                    incidents.report(Incidents.Kind.SERVER_LOST, entry.server().name(), "no heartbeat for "
                            + entry.heartbeatAge().toSeconds() + "s and no clean shutdown: crashed, killed or lost the database"));
        } catch (DatabaseException e) {
            logger.warn("Could not tell whether {} stopped cleanly", gone, e);
        }
    }

    /**
     * Once per broken row, not on every poll; a row that gets fixed and breaks again is reported again. The server
     * behind it stays registered while its heartbeat is fresh, but no group sends anyone there.
     */
    private void warnUnreadable(Set<String> unreadable) {
        unreadable.stream().filter(name -> !warnedUnreadable.contains(name))
                .forEach(name -> logger.warn("Skipping {} in bc_servers: its row cannot be read, check its state", name));
        warnedUnreadable.clear();
        warnedUnreadable.addAll(unreadable);
    }

    private static ServerInfo info(ServerIdentity server) {
        return new ServerInfo(server.name(), InetSocketAddress.createUnresolved(server.host(), server.port()));
    }

    private void register(ServerIdentity server) {
        var info = info(server);
        var current = registered.get(server.name());
        if (info.equals(current)) {
            return;
        }
        if (current != null) {
            proxy.unregisterServer(current);
        } else if (proxy.getServer(server.name()).isPresent()) {
            return;
        }
        proxy.registerServer(info);
        registered.put(server.name(), info);
        logger.info("Registered {} ({}) at {}:{}", server.name(), server.group(), server.host(), server.port());
    }
}
