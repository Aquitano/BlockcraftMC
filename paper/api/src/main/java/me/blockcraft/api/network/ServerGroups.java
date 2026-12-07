package me.blockcraft.api.network;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.network.GroupState;
import me.blockcraft.common.network.GroupStateRepository;
import me.blockcraft.common.network.GroupStatus;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerRepository;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Availability and population of every server group, read from {@code bc_servers} and {@code bc_server_groups} once
 * for all plugins on this server. Each table is read again when the database announces a change to it, player counts
 * included, and on a timer besides while this server is active: a crashed server announces nothing, so the servers are
 * re-read often enough to drop it once its heartbeat goes stale.
 */
public final class ServerGroups {

    private record Subscriber(Plugin owner, Runnable action) {
    }

    private final Plugin plugin;
    private final ServerRepository servers;
    private final GroupStateRepository states;
    private final int staleSeconds;
    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
    private List<ServerRecord> live = List.of();
    private Map<String, GroupState> onDemand = Map.of();
    private volatile Map<String, GroupStatus> groups = Map.of();
    private final List<BukkitTask> tasks = new CopyOnWriteArrayList<>();

    /** {@code states} tells a game whose server sleeps on demand, or is starting, from one that is down. */
    public ServerGroups(Plugin plugin, ServerRepository servers, GroupStateRepository states, int staleSeconds) {
        this.plugin = plugin;
        this.servers = servers;
        this.states = states;
        this.staleSeconds = staleSeconds;
    }

    public GroupStatus status(String group) {
        return groups.getOrDefault(group, GroupStatus.OFFLINE);
    }

    /** Every group with a live server or a state on demand. */
    public Set<String> known() {
        return groups.keySet();
    }

    /** Runs {@code action} on the main thread after every refresh, for as long as {@code owner} is enabled. */
    public void onRefresh(Plugin owner, Runnable action) {
        subscribers.add(new Subscriber(owner, action));
    }

    public void start(Database database, long serverTicks, long stateTicks) {
        database.listen("bc_servers", server -> refreshServers(), this::refreshServers);
        database.listen("bc_server_groups", group -> refreshStates(), this::refreshStates);
        var quiet = database.quiet();
        tasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, quiet.whileActive(this::refreshServers),
                0L, serverTicks));
        tasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, quiet.whileActive(this::refreshStates),
                0L, stateTicks));
    }

    public void stop() {
        tasks.forEach(BukkitTask::cancel);
    }

    /** Synchronized, so a read that started earlier never replaces one that started later. */
    private synchronized void refreshServers() {
        try {
            live = servers.alive(staleSeconds);
        } catch (DatabaseException e) {
            plugin.getSLF4JLogger().warn("Could not read bc_servers: {}", e.getCause().getMessage());
            return;
        }
        publish();
    }

    private synchronized void refreshStates() {
        try {
            onDemand = states.all();
        } catch (DatabaseException e) {
            plugin.getSLF4JLogger().warn("Could not read bc_server_groups: {}", e.getCause().getMessage());
            return;
        }
        publish();
    }

    private void publish() {
        var statuses = new HashMap<>(live.stream().collect(Collectors.groupingBy(ServerRecord::group,
                Collectors.collectingAndThen(Collectors.toList(), GroupStatus::of))));
        onDemand.forEach((group, state) -> statuses.put(group, statuses.getOrDefault(group, GroupStatus.OFFLINE).withOnDemand(state)));
        groups = Map.copyOf(statuses);
        if (plugin.isEnabled() && !subscribers.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> subscribers.stream()
                    .filter(subscriber -> subscriber.owner().isEnabled())
                    .forEach(subscriber -> subscriber.action().run()));
        }
    }
}
