package me.blockcraft.api.game;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** One game's legacy stats table; they share a layout. */
public final class StatsRepository {

    /** One player's numbers from a round, to add to their row. */
    public record Row(UUID player, String name, Stats delta) {
    }

    private final Database db;
    private final String table;

    public StatsRepository(Database db, StatsTable game) {
        this.db = db;
        this.table = game.table;
    }

    public Stats get(UUID player) {
        return db.queryOne("SELECT KILLS, DEATHS, WIN, LOSE, COINS FROM " + table + " WHERE UUID = ?",
                row -> new Stats(row.getInt("KILLS"), row.getInt("DEATHS"), row.getInt("WIN"), row.getInt("LOSE"), row.getInt("COINS")),
                player).orElse(Stats.EMPTY);
    }

    public void add(UUID player, String name, Stat stat, int delta) {
        String column = stat.column();
        db.update("INSERT INTO " + table + " (UUID, NAME, " + column + ") VALUES (?, ?, ?) "
                + "ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, " + column + " = " + table + "." + column + " + EXCLUDED." + column,
                player, name, delta);
    }

    /** Adds a whole round's numbers to each player's row in one round trip, all rows or none. */
    public void add(Collection<Row> rows) {
        db.batch("INSERT INTO " + table + " (UUID, NAME, KILLS, DEATHS, WIN, LOSE, COINS) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, KILLS = " + table + ".KILLS + EXCLUDED.KILLS, "
                        + "DEATHS = " + table + ".DEATHS + EXCLUDED.DEATHS, WIN = " + table + ".WIN + EXCLUDED.WIN, "
                        + "LOSE = " + table + ".LOSE + EXCLUDED.LOSE, COINS = " + table + ".COINS + EXCLUDED.COINS",
                rows.stream().sorted(Comparator.comparing(Row::player, Sql.LOCK_ORDER)).map(row -> new Object[]{row.player(), row.name(),
                        row.delta().kills(), row.delta().deaths(), row.delta().wins(), row.delta().losses(), row.delta().points()}).toList());
    }

    /** The top of the board with each row's player, for a face or a skin next to the name. */
    public List<Leader> leaders(Stat stat, int limit) {
        String column = stat.column();
        return db.queryList("SELECT UUID, NAME, " + column + " FROM " + table + " ORDER BY " + column + " DESC LIMIT ?",
                row -> new Leader(row.getObject("UUID", UUID.class), String.valueOf(row.getString("NAME")), row.getInt(column)), limit);
    }

    /** Where {@code player} stands for {@code stat}, ties sharing the better place; empty without a row. */
    public Optional<Placing> placing(UUID player, Stat stat) {
        String column = stat.column();
        return db.queryOne("SELECT " + column + " AS value, (SELECT COUNT(*) FROM " + table + " other WHERE other." + column
                        + " > own." + column + ") + 1 AS place FROM " + table + " own WHERE own.UUID = ?",
                row -> new Placing(row.getInt("place"), row.getInt("value")), player);
    }
}
