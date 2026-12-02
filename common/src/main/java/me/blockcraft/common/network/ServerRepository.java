package me.blockcraft.common.network;

import me.blockcraft.common.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Backend servers announce themselves here and the proxy registers whatever is alive, so no server list is
 * maintained by hand. Timestamps come from the database clock so the servers' clocks need not agree.
 */
public final class ServerRepository {

    /** One row of {@code bc_servers} with the age of its heartbeat, stale or not. */
    public record Entry(ServerRecord server, Duration heartbeatAge) {
    }

    private static final String COLUMNS = "name, group_name, host, port, state, online, max_players, tps, mspt, occupancy, "
            + "trunc(EXTRACT(EPOCH FROM CURRENT_TIMESTAMP - heartbeat))::bigint AS heartbeat_age";

    private final Database db;

    public ServerRepository(Database db) {
        this.db = db;
    }

    public void heartbeat(ServerIdentity server, ServerStatus status) {
        db.update("""
                INSERT INTO bc_servers (name, group_name, host, port, state, online, max_players, tps, mspt, heartbeat)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (name) DO UPDATE SET group_name = EXCLUDED.group_name, host = EXCLUDED.host, port = EXCLUDED.port,
                    state = EXCLUDED.state, online = EXCLUDED.online, max_players = EXCLUDED.max_players,
                    tps = EXCLUDED.tps, mspt = EXCLUDED.mspt, heartbeat = CURRENT_TIMESTAMP""",
                server.name(), server.group(), server.host(), server.port(),
                status.state().name(), status.online(), status.maxPlayers(), status.tps(), status.mspt());
    }

    /** The proxy's own counts, which the heartbeat leaves alone. */
    public void occupancy(Map<String, Integer> counts) {
        if (counts.isEmpty()) return;
        db.transaction(connection -> {
            try (var update = connection.prepareStatement("UPDATE bc_servers SET occupancy = ? WHERE name = ?")) {
                for (var entry : counts.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                    update.setInt(1, entry.getValue());
                    update.setString(2, entry.getKey());
                    update.addBatch();
                }
                update.executeBatch();
            }
            return null;
        });
    }

    public void delete(String name) {
        db.update("DELETE FROM bc_servers WHERE name = ?", name);
    }

    public List<ServerRecord> alive(int staleAfterSeconds) {
        return alive(staleAfterSeconds, name -> {
        });
    }

    /** A row this build cannot read, such as a state it does not know, is left out and its name handed to {@code unreadable}. */
    public List<ServerRecord> alive(int staleAfterSeconds, Consumer<String> unreadable) {
        var alive = new ArrayList<ServerRecord>();
        for (var row : db.queryList("SELECT " + COLUMNS + " FROM bc_servers WHERE heartbeat > CURRENT_TIMESTAMP - make_interval(secs => ?)",
                result -> Map.entry(result.getString("name"), readable(result)), staleAfterSeconds)) {
            row.getValue().ifPresentOrElse(alive::add, () -> unreadable.accept(row.getKey()));
        }
        return alive;
    }

    /** Every announced server, stale ones included, for the staff overview. */
    public List<Entry> all() {
        return db.queryList("SELECT " + COLUMNS + " FROM bc_servers ORDER BY group_name, name",
                row -> {
                    var age = Duration.ofSeconds(row.getLong("heartbeat_age"));
                    return readable(row).map(server -> new Entry(server, age));
                }).stream().flatMap(Optional::stream).toList();
    }

    private static Optional<ServerRecord> readable(ResultSet row) throws SQLException {
        try {
            return Optional.of(record(row));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    private static ServerRecord record(ResultSet row) throws SQLException {
        return new ServerRecord(
                new ServerIdentity(row.getString("name"), row.getString("group_name"), row.getString("host"), row.getInt("port")),
                new ServerStatus(ServerState.valueOf(row.getString("state")), row.getInt("online"), row.getInt("max_players"),
                        row.getDouble("tps"), row.getDouble("mspt")),
                row.getInt("occupancy"));
    }
}
