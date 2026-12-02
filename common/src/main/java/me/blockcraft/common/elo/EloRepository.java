package me.blockcraft.common.elo;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Ranked ratings in {@code bc_elo}, one row per player and season. A season nobody played yet has no rows, so
 * every player starts it fresh; past seasons stay as they ended.
 */
public final class EloRepository {

    private final Database db;
    private final EloFormula formula;

    public EloRepository(Database db, EloFormula formula) {
        this.db = db;
        this.formula = formula;
    }

    public EloFormula formula() {
        return formula;
    }

    public EloRating get(UUID player, Season season) {
        return db.queryOne("SELECT rating, wins, losses FROM bc_elo WHERE player_uuid = ? AND season = ?",
                EloRepository::rating, player, season.key()).orElse(EloRating.fresh(formula));
    }

    /** By the name the player carried at their last ranked round of the season. */
    public Optional<EloRating> byName(String name, Season season) {
        return db.queryOne("SELECT rating, wins, losses FROM bc_elo WHERE name = ?::citext AND season = ?",
                EloRepository::rating, name, season.key());
    }

    public List<EloEntry> top(Season season, int limit) {
        return db.queryList("SELECT name, rating FROM bc_elo WHERE season = ? ORDER BY rating DESC, wins DESC LIMIT ?",
                row -> new EloEntry(row.getString("name"), row.getInt("rating")), season.key(), limit);
    }

    /** Blocking; both rows are locked while the step is computed, so concurrent rounds never lose a result. */
    public EloMatch settle(UUID winner, String winnerName, UUID loser, String loserName, Season season) {
        return db.transaction(sql -> {
            sql.batch("INSERT INTO bc_elo (player_uuid, season, rating, name) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
                    Stream.of(Map.entry(winner, winnerName), Map.entry(loser, loserName)).sorted(Map.Entry.comparingByKey(Sql.LOCK_ORDER))
                            .map(player -> new Object[]{player.getKey(), season.key(), formula.startRating(), player.getValue()}).toList());
            var before = sql.queryList("SELECT player_uuid, rating, wins, losses FROM bc_elo WHERE player_uuid IN (?, ?) AND season = ? ORDER BY player_uuid FOR UPDATE",
                            row -> Map.entry(row.getObject("player_uuid", UUID.class), rating(row)), winner, loser, season.key())
                    .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            var winnerBefore = before.get(winner);
            var loserBefore = before.get(loser);
            int delta = formula.delta(winnerBefore.rating(), loserBefore.rating());
            var match = new EloMatch(delta, winnerBefore.won(delta), loserBefore.lost(delta));
            sql.batch("UPDATE bc_elo SET rating = ?, wins = ?, losses = ?, name = ?, updated_at = NOW() WHERE player_uuid = ? AND season = ?", List.of(
                    row(match.winner(), winnerName, winner, season),
                    row(match.loser(), loserName, loser, season)));
            return match;
        });
    }

    private static Object[] row(EloRating rating, String name, UUID player, Season season) {
        return new Object[]{rating.rating(), rating.wins(), rating.losses(), name, player, season.key()};
    }

    private static EloRating rating(ResultSet row) throws SQLException {
        return new EloRating(row.getInt("rating"), row.getInt("wins"), row.getInt("losses"));
    }
}
