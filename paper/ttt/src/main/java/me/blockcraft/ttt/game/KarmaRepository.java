package me.blockcraft.ttt.game;

import me.blockcraft.common.db.Database;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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
     * saved meanwhile keeps its change too; a player without a row starts from {@code rules.start()}.
     */
    public void add(Map<UUID, Integer> changes, Karma rules) {
        db.batch("INSERT INTO bc_ttt_karma (UUID, KARMA) VALUES (?, LEAST(?, GREATEST(0, ? + ?))) "
                        + "ON CONFLICT (UUID) DO UPDATE SET KARMA = LEAST(?, GREATEST(0, bc_ttt_karma.KARMA + ?))",
                changes.entrySet().stream().map(change -> new Object[]{change.getKey(), rules.max(), rules.start(), change.getValue(),
                        rules.max(), change.getValue()}).toList());
    }
}
