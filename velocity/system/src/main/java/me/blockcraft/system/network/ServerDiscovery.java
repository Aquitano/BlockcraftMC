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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Mirrors {@code bc_servers} into the proxy's server list: backends appear when their heartbeat does and vanish
 * when it goes stale. A quiet server stopped its heartbeat, so a status ping, which needs no database, confirms it
 * every {@code staleSeconds} instead; it is trusted until a ping goes unanswered. Servers listed in velocity.toml are
 * left alone. A server that stops cleanly, as after every round and when the waker puts it to sleep, deletes its row
 * on the way down, so one that vanishes with its row still there crashed, was killed or lost the database, and is
 * recorded as an incident.
 */
public final class ServerDiscovery implements Runnable {

    private static final PingOptions QUIET_PING = PingOptions.builder().timeout(Duration.ofSeconds(5)).build();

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
    private final Map<String, ServerInfo> registered = new HashMap<>();
    private final Set<String> warnedUnreadable = new HashSet<>();
    private final Map<String, Instant> pinged = new HashMap<>();
    private final Set<String> unanswered = ConcurrentHashMap.newKeySet();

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
    }

    @Override
    public synchronized void run() {
        List<ServerRecord> alive;
        var unreadable = new HashSet<String>();
        try {
            alive = answering(servers.alive(staleSeconds, unreadable::add));
            warnUnreadable(unreadable);
        } catch (DatabaseException e) {
            logger.warn("Could not read bc_servers, keeping the current server list", e);
            return;
        }
        var aliveNames = alive.stream().map(ServerRecord::name).toList();
        var gone = new ArrayList<String>();
        registered.keySet().removeIf(name -> {
            if (aliveNames.contains(name) || unreadable.contains(name)) {
                return false;
            }
            proxy.unregisterServer(registered.get(name));
            logger.info("Unregistered {}", name);
            gone.add(name);
            return true;
        });
        recordUnclean(gone);
        alive.forEach(server -> register(server.identity()));
        directory.update(alive);
        lobbyAlert.check();
        lagAlert.check(alive.stream().filter(server -> !server.quiet()).toList());
        afterPoll.run();
    }

    /**
     * The first login after a quiet spell wakes the proxy and waits for a read, since the last one is too old to route
     * by, so the player lands in the lobby on the first try. Only a login that passed authentication wakes it, so
     * strangers trying to log in cannot keep the database awake. A second read covers a first one that timed out while
     * Neon resumed the compute.
     */
    @Subscribe
    public EventTask onLogin(LoginEvent event) {
        quiet.observe(true, Instant.now());
        return EventTask.async(() -> {
            for (int attempt = 0; attempt < 2 && !directory.fresh(); attempt++) {
                run();
            }
        });
    }

    private List<ServerRecord> answering(List<ServerRecord> alive) {
        var quiet = alive.stream().filter(ServerRecord::quiet).toList();
        var names = quiet.stream().map(ServerRecord::name).collect(Collectors.toSet());
        pinged.keySet().retainAll(names);
        unanswered.retainAll(names);
        var now = Instant.now();
        for (var server : quiet) {
            var last = pinged.get(server.name());
            if (last == null || !now.isBefore(last.plusSeconds(staleSeconds))) {
                pinged.put(server.name(), now);
                ping(server.identity());
            }
        }
        return alive.stream().filter(server -> !server.quiet() || !unanswered.contains(server.name())).toList();
    }

    private void ping(ServerIdentity server) {
        proxy.createRawRegisteredServer(info(server)).ping(QUIET_PING).whenComplete((reply, failure) -> {
            if (failure == null) {
                unanswered.remove(server.name());
            } else {
                unanswered.add(server.name());
            }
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
