package me.blockcraft.common.coins;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;
import me.blockcraft.common.moderation.PlayerRepository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class CoinsRepository {

    public record Account(UUID uuid, String name) {
    }

    public record Balance(String name, int coins) {
    }

    private final Database db;
    private final PlayerRepository players;

    public CoinsRepository(Database db) {
        this.db = db;
        this.players = new PlayerRepository(db);
    }

    public int get(UUID player) {
        return get(db, player);
    }

    public static int get(Sql sql, UUID player) {
        return sql.queryOne("SELECT COINS FROM VCOINS WHERE UUID = ?", row -> row.getInt("COINS"), player).orElse(0);
    }

    /** The balance of each of the players in one query; 0 for those without an account, like {@link #get}. */
    public Map<UUID, Integer> balances(Collection<UUID> players) {
        var balances = new HashMap<UUID, Integer>();
        players.forEach(player -> balances.put(player, 0));
        db.queryList("SELECT UUID, COINS FROM VCOINS WHERE UUID = ANY(?)", row -> Map.entry(row.getObject("UUID", UUID.class), row.getInt("COINS")),
                new Sql.UuidArray(players)).forEach(balance -> balances.put(balance.getKey(), balance.getValue()));
        return balances;
    }

    /** Whoever last logged in under {@code name}, or else a legacy account that still carries it. */
    public Optional<Account> account(String name) {
        return players.byName(name).map(known -> new Account(known.uuid(), known.name()))
                .or(() -> db.queryOne("SELECT UUID, NAME FROM VCOINS WHERE NAME = ?::citext LIMIT 1",
                        row -> new Account(row.getObject("UUID", UUID.class), row.getString("NAME")), name));
    }

    public List<Balance> top(int limit) {
        return db.queryList("SELECT NAME, COINS FROM VCOINS WHERE NAME IS NOT NULL ORDER BY COINS DESC LIMIT ?",
                row -> new Balance(row.getString("NAME"), row.getInt("COINS")), limit);
    }

    /** Opens the account with the starting balance on first sight; afterwards only the name is refreshed. */
    public void register(UUID player, String name, int startingCoins) {
        db.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, ?, ?) ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME",
                player, name, startingCoins);
    }

    public boolean has(UUID player, int amount) {
        return get(player) >= amount;
    }

    public void set(UUID player, String name, int coins) {
        db.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, ?, ?) ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, COINS = EXCLUDED.COINS",
                player, name, coins);
    }

    public void add(UUID player, String name, int amount) {
        add(db, player, name, amount);
    }

    /**
     * Credits {@code amount}, opening the account if needed; {@code sql} is the database or the transaction the credit
     * belongs to. {@link #withdraw} takes coins away.
     */
    public static void add(Sql sql, UUID player, String name, int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Cannot add " + amount + " coins; withdraw takes coins away");
        }
        sql.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, ?, ?) "
                + "ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, COINS = VCOINS.COINS + EXCLUDED.COINS", player, name, amount);
    }

    public boolean withdraw(UUID player, String name, int amount) {
        return withdraw(db, player, name, amount);
    }

    /** Returns false and leaves the balance untouched if the player cannot afford it. */
    public static boolean withdraw(Sql sql, UUID player, String name, int amount) {
        return sql.update("UPDATE VCOINS SET COINS = COINS - ?, NAME = ? WHERE UUID = ? AND COINS >= ?", amount, name, player, amount) > 0;
    }
}
