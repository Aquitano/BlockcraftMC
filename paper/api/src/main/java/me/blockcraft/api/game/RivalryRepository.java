package me.blockcraft.api.game;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** How often each account has killed each other one, in any game, in {@code bc_rivalries}. */
final class RivalryRepository {

    record Rivalry(UUID killer, UUID victim, int kills) {
    }

    private final Database db;

    RivalryRepository(Database db) {
        this.db = db;
    }

    void add(UUID killer, UUID victim) {
        db.update("INSERT INTO bc_rivalries (killer_uuid, victim_uuid, kills) VALUES (?, ?, 1) "
                + "ON CONFLICT (killer_uuid, victim_uuid) DO UPDATE SET kills = bc_rivalries.kills + 1", killer, victim);
    }

    /** Every kill count between two of {@code players}. */
    List<Rivalry> among(Collection<UUID> players) {
        var ids = new Sql.UuidArray(players);
        return db.queryList("SELECT killer_uuid, victim_uuid, kills FROM bc_rivalries WHERE killer_uuid = ANY(?) AND victim_uuid = ANY(?)",
                row -> new Rivalry(row.getObject("killer_uuid", UUID.class), row.getObject("victim_uuid", UUID.class), row.getInt("kills")),
                ids, ids);
    }
}
