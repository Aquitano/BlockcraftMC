package me.blockcraft.api.network;

import me.blockcraft.common.db.DatabaseConfig;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.db.QuietMode;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRepository;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Announces this server in {@code bc_servers} while it runs so the proxy can register it without configuration. A
 * quiet server beats until its row is marked quiet and then only when its presence changes, until a player arrives:
 * a row left unmarked would go stale, and the proxy would stop sending the player who could wake it.
 * Every beat runs on one thread, so a beat that read an older state can never commit after a newer one, and none
 * lands after {@link #stop()} removed the row.
 */
public final class ServerHeartbeat implements Listener {

    private static final Duration DRAIN_TIMEOUT = Duration.ofSeconds(10);

    private final Plugin plugin;
    private final ServerRepository servers;
    private final ServerIdentity self;
    private final ServerPresence presence;
    private final QuietMode quiet;
    private final AtomicBoolean failing = new AtomicBoolean();
    private final AtomicBoolean loaded = new AtomicBoolean();
    private volatile Duration interval;
    private volatile boolean stopped;
    private volatile boolean markedQuiet;
    private final ScheduledExecutorService beats = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("BlockcraftAPI heartbeat").daemon().factory());

    public ServerHeartbeat(Plugin plugin, ServerRepository servers, ServerIdentity self, ServerPresence presence,
                           QuietMode quiet) {
        this.plugin = plugin;
        this.servers = servers;
        this.self = self;
        this.presence = presence;
        this.quiet = quiet;
        presence.onChange(this::beatNow);
        quiet.subscribe(state -> beatNow());
    }

    /**
     * Name: {@code BLOCKCRAFT_SERVER_NAME}, else the hostname (the container or pod name in Docker and Kubernetes).
     * Group: {@code BLOCKCRAFT_SERVER_GROUP}, else the name. Host: {@code BLOCKCRAFT_SERVER_HOST}, else the address
     * of the interface that reaches the database, which is the one the proxy on the same network reaches too.
     */
    public static ServerIdentity local(DatabaseConfig database, int port) {
        String name = env("BLOCKCRAFT_SERVER_NAME").or(() -> env("HOSTNAME"))
                .orElseThrow(() -> new IllegalStateException("Neither BLOCKCRAFT_SERVER_NAME nor HOSTNAME is set"));
        return new ServerIdentity(name, env("BLOCKCRAFT_SERVER_GROUP").orElse(name),
                env("BLOCKCRAFT_SERVER_HOST").orElseGet(() -> routeSource(database)), port);
    }

    public ServerIdentity self() {
        return self;
    }

    /**
     * Arms the heartbeat; the first beat goes out on {@link ServerLoadEvent}, once the server takes connections. A row
     * written during startup would have the proxy send players, or a whole queue waiting for this server, into a
     * server that still refuses them.
     */
    public void start(Duration interval) {
        this.interval = interval;
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        if (interval != null && loaded.compareAndSet(false, true)) {
            beats.scheduleWithFixedDelay(this::tick, 0L, interval.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** Queued beats are dropped and a stuck one is interrupted, so nothing announces the server after its row is gone. */
    public void stop() {
        stopped = true;
        beats.shutdown();
        try {
            if (!beats.awaitTermination(DRAIN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                beats.shutdownNow();
                plugin.getSLF4JLogger().warn("A heartbeat was still running after {}s", DRAIN_TIMEOUT.toSeconds());
            }
        } catch (InterruptedException e) {
            beats.shutdownNow();
            Thread.currentThread().interrupt();
        }
        try {
            servers.delete(self.name());
        } catch (DatabaseException e) {
            plugin.getSLF4JLogger().warn("Could not unregister {}, the proxy drops it once the heartbeat is stale", self.name());
        }
    }

    private void beatNow() {
        if (!beats.isShutdown()) {
            beats.execute(this::beat);
        }
    }

    private void tick() {
        if (!quiet.quiet() || !markedQuiet) {
            beat();
        }
    }

    private void beat() {
        if (stopped || !loaded.get()) {
            return;
        }
        try {
            boolean quietNow = quiet.quiet();
            servers.heartbeat(self, presence.status(), quietNow);
            markedQuiet = quietNow;
            if (failing.getAndSet(false)) {
                plugin.getSLF4JLogger().info("Heartbeat recovered");
            }
        } catch (DatabaseException e) {
            if (!failing.getAndSet(true)) {
                plugin.getSLF4JLogger().warn("Heartbeat failed, retrying quietly until it recovers: {}", e.getCause().getMessage());
            }
        } catch (RuntimeException e) {
            // Escaping the executor would cancel every later beat.
            plugin.getSLF4JLogger().warn("Heartbeat failed", e);
        }
    }

    private static String routeSource(DatabaseConfig database) {
        try (var socket = new DatagramSocket()) {
            socket.connect(new InetSocketAddress(database.host(), database.port()));
            return socket.getLocalAddress().getHostAddress();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Could not determine the address to announce, set BLOCKCRAFT_SERVER_HOST", e);
        }
    }

    private static Optional<String> env(String key) {
        return Optional.ofNullable(System.getenv(key)).filter(value -> !value.isBlank());
    }
}
