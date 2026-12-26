package me.blockcraft.api.game;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** What a menu or the achievement check reads about players: coins, stats and unlocks, in one query for all of them. */
public final class PlayerTotals {

    /** {@code owned} holds the unlocks under the prefixes asked for. */
    public record Totals(int coins, Map<StatsTable, Stats> stats, Set<String> owned) {

        public Stats stats(StatsTable game) {
            return stats.getOrDefault(game, Stats.EMPTY);
        }
    }

    private final Database db;

    public PlayerTotals(Database db) {
        this.db = db;
    }

    public Totals of(UUID player, Collection<StatsTable> games, Collection<String> prefixes) {
        return of(List.of(player), games, prefixes).get(player);
    }

    /** Every player of {@code players} has an entry, empty without any rows. */
    public Map<UUID, Totals> of(Collection<UUID> players, Collection<StatsTable> games, Collection<String> prefixes) {
        var columns = games.stream()
                .map(game -> ", (SELECT ARRAY[KILLS, DEATHS, WIN, LOSE, COINS] FROM " + game.table + " WHERE UUID = p.id) AS " + game.table)
                .collect(Collectors.joining());
        return db.queryList("SELECT p.id, COALESCE((SELECT COINS FROM VCOINS WHERE UUID = p.id), 0) AS coins, "
                        + "ARRAY(SELECT item FROM bc_unlocks WHERE player_uuid = p.id AND item ^@ ANY(?)) AS owned" + columns
                        + " FROM unnest(?) AS p(id)",
                row -> Map.entry(row.getObject("id", UUID.class), new Totals(row.getInt("coins"), stats(row, games),
                        Set.of((String[]) row.getArray("owned").getArray()))),
                prefixes.toArray(String[]::new), new Sql.UuidArray(players))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Map<StatsTable, Stats> stats(ResultSet row, Collection<StatsTable> games) throws SQLException {
        var stats = new EnumMap<StatsTable, Stats>(StatsTable.class);
        for (var game : games) {
            var numbers = row.getArray(game.table);
            if (numbers != null) {
                var values = (Integer[]) numbers.getArray();
                stats.put(game, new Stats(values[0], values[1], values[2], values[3], values[4]));
            }
        }
        return stats;
    }
}
