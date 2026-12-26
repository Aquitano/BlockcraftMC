package me.blockcraft.common.round;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** One recap per player in {@code bc_round_recaps}: the game writes it at the end of a round, the lobby takes it. */
public final class RoundRecapRepository {

    private final Database db;

    public RoundRecapRepository(Database db) {
        this.db = db;
    }

    /** All recaps in one round trip, all or none. */
    public void save(Map<UUID, RoundRecap> recaps) {
        db.batch("INSERT INTO bc_round_recaps (player_uuid, game, won, winners, kills, deaths, best_streak, coins, xp, ended_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW()) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET game = EXCLUDED.game, won = EXCLUDED.won, winners = EXCLUDED.winners, "
                        + "kills = EXCLUDED.kills, deaths = EXCLUDED.deaths, best_streak = EXCLUDED.best_streak, "
                        + "coins = EXCLUDED.coins, xp = EXCLUDED.xp, ended_at = NOW()",
                recaps.entrySet().stream().sorted(Map.Entry.comparingByKey(Sql.LOCK_ORDER)).map(entry -> {
                    var recap = entry.getValue();
                    return new Object[]{entry.getKey(), recap.game(), recap.won(), recap.winners(), recap.kills(), recap.deaths(),
                            recap.bestStreak(), recap.coins(), recap.xp()};
                }).toList());
    }

    /** The recap waiting for the player if its round ended within {@code maxAge}; whatever waited is gone afterwards. */
    public Optional<RoundRecap> take(UUID player, Duration maxAge) {
        return db.queryOne("DELETE FROM bc_round_recaps WHERE player_uuid = ? RETURNING game, won, winners, kills, deaths, "
                        + "best_streak, coins, xp, ended_at >= NOW() - make_interval(secs => ?) AS fresh",
                row -> row.getBoolean("fresh") ? new RoundRecap(row.getString("game"), row.getBoolean("won"), row.getString("winners"),
                        row.getInt("kills"), row.getInt("deaths"), row.getInt("best_streak"), row.getInt("coins"), row.getInt("xp")) : null,
                player, maxAge.toSeconds());
    }
}
