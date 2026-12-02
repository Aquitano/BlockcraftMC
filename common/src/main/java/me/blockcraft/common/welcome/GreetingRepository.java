package me.blockcraft.common.welcome;

import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.Database;

import java.util.List;
import java.util.UUID;

/**
 * Who greeted whom on their first visit, in {@code bc_greetings}. The backend that saw the greeting writes it and
 * the proxy reads it back for the newcomer; a greeter counts once per newcomer, under the name others saw then.
 */
public final class GreetingRepository {

    private final Database db;

    public GreetingRepository(Database db) {
        this.db = db;
    }

    public enum Outcome { ALREADY_GREETED, PAID, UNPAID }

    public Outcome reward(UUID greeter, String shownName, String accountName, UUID newcomer, int amount, int dailyCap) {
        return db.transaction(sql -> {
            if (sql.queryOne("SELECT 1 FROM bc_players WHERE uuid = ? FOR UPDATE", row -> true, greeter.toString()).isEmpty()) {
                return Outcome.ALREADY_GREETED;
            }
            if (sql.update("INSERT INTO bc_greetings (greeter_uuid, newcomer_uuid, greeter_name) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                    greeter.toString(), newcomer.toString(), shownName) == 0) {
                return Outcome.ALREADY_GREETED;
            }
            int today = sql.queryOne("SELECT COUNT(*) FROM bc_greetings WHERE greeter_uuid = ? AND greeted_at >= CURRENT_DATE",
                    row -> row.getInt(1), greeter.toString()).orElse(0);
            if (today > dailyCap || amount <= 0) {
                return Outcome.UNPAID;
            }
            CoinsRepository.add(sql, greeter, accountName, amount);
            return Outcome.PAID;
        });
    }

    /** The names the newcomer's greeters were seen under, first greeting first. */
    public List<String> greeters(UUID newcomer) {
        return db.queryList("SELECT greeter_name FROM bc_greetings WHERE newcomer_uuid = ? ORDER BY greeted_at, greeter_name",
                row -> row.getString("greeter_name"), newcomer.toString());
    }

    /** How many newcomers the player has greeted. */
    public int greetedBy(UUID greeter) {
        return db.queryOne("SELECT COUNT(*) FROM bc_greetings WHERE greeter_uuid = ?", row -> row.getInt(1), greeter.toString()).orElse(0);
    }
}
