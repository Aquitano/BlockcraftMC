package me.blockcraft.common.xp;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Network-wide experience points, one row per player; the level is derived from the total. */
public final class XpRepository {

    private static final String ADD = "ON CONFLICT (player_uuid) DO UPDATE SET xp = bc_xp.xp + EXCLUDED.xp RETURNING player_uuid, xp";

    private final Database db;

    public XpRepository(Database db) {
        this.db = db;
    }

    public long get(UUID player) {
        return db.queryOne("SELECT xp FROM bc_xp WHERE player_uuid = ?", row -> row.getLong("xp"), player).orElse(0L);
    }

    /** Returns the total after the change. */
    public long add(UUID player, long amount) {
        return db.queryOne("INSERT INTO bc_xp (player_uuid, xp) VALUES (?, ?) " + ADD, row -> row.getLong("xp"), player, amount)
                .orElseThrow();
    }

    /** Adds {@code amount} to each of the distinct {@code players} in one statement; returns each total after the change. */
    public Map<UUID, Long> add(Collection<UUID> players, long amount) {
        return db.queryList("INSERT INTO bc_xp (player_uuid, xp) SELECT id, ? FROM unnest(?) AS id " + ADD,
                        row -> Map.entry(row.getObject("player_uuid", UUID.class), row.getLong("xp")),
                        amount, new Sql.UuidArray(players.stream().sorted(Sql.LOCK_ORDER).toList()))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
