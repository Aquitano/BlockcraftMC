package me.blockcraft.ttt.game;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** Every player's karma, the one table TTT keeps for itself and shares between the TTT servers. */
public final class KarmaRepository {

    private final Database db;

    public KarmaRepository(Database db) {
        this.db = db;
    }

    public Optional<Integer> get(UUID player) {
        return db.queryOne("SELECT KARMA FROM bc_ttt_karma WHERE UUID = ?", row -> row.getInt("KARMA"), player);
    }

    /**
     * Adds each player's change since their karma was loaded to whatever is stored now, so a round another TTT server
     * saved meanwhile keeps its change too; a player without a row starts from {@code rules.start()}. Returns each
     * player's stored total afterwards, read while the rows are still locked.
     */
    public Map<UUID, Integer> add(Map<UUID, Integer> changes, Karma rules) {
        return db.transaction(sql -> {
            sql.batch("INSERT INTO bc_ttt_karma (UUID, KARMA) VALUES (?, LEAST(?, GREATEST(0, ? + ?))) "
                            + "ON CONFLICT (UUID) DO UPDATE SET KARMA = LEAST(?, GREATEST(0, bc_ttt_karma.KARMA + ?))",
                    changes.entrySet().stream().sorted(Map.Entry.comparingByKey(Sql.LOCK_ORDER)).map(change -> new Object[]{change.getKey(),
                            rules.max(), rules.start(), change.getValue(), rules.max(), change.getValue()}).toList());
            return sql.queryList("SELECT UUID, KARMA FROM bc_ttt_karma WHERE UUID = ANY(?)",
                            row -> Map.entry(row.getObject("UUID", UUID.class), row.getInt("KARMA")), new Sql.UuidArray(changes.keySet()))
                    .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        });
    }
}
