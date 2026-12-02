package me.blockcraft.ttt.game;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Every player's karma, the one table TTT keeps for itself and shares between the TTT servers. */
public final class KarmaRepository {

    private final Database db;

    public KarmaRepository(Database db) {
        this.db = db;
    }

    /** Each player's stored karma in one query; {@code rules.start()} for a player without a row. */
    public Map<UUID, Integer> get(Collection<UUID> players, Karma rules) {
        var karma = new HashMap<UUID, Integer>();
        players.forEach(player -> karma.put(player, rules.start()));
        db.queryList("SELECT UUID, KARMA FROM bc_ttt_karma WHERE UUID = ANY(?)", row -> Map.entry(row.getObject("UUID", UUID.class), row.getInt("KARMA")),
                new Sql.UuidArray(players)).forEach(stored -> karma.put(stored.getKey(), stored.getValue()));
        return karma;
    }

    /**
     * Adds each player's change to whatever is stored now, so a round another TTT server saved meanwhile keeps its
     * change too; a player without a row starts from {@code rules.start()}.
     */
    public void add(Map<UUID, Integer> changes, Karma rules) {
        db.batch("INSERT INTO bc_ttt_karma (UUID, KARMA) VALUES (?, LEAST(?, GREATEST(0, ? + ?))) "
                        + "ON CONFLICT (UUID) DO UPDATE SET KARMA = LEAST(?, GREATEST(0, bc_ttt_karma.KARMA + ?))",
                changes.entrySet().stream().sorted(Map.Entry.comparingByKey(Sql.LOCK_ORDER)).map(change -> new Object[]{change.getKey(),
                        rules.max(), rules.start(), change.getValue(), rules.max(), change.getValue()}).toList());
    }
}
