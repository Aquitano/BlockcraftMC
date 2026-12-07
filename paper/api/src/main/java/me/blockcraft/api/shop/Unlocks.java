package me.blockcraft.api.shop;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Everything a player has unlocked anywhere on the network, one row per item. Items are namespaced keys such as
 * {@code lobby.head.mario} or {@code qsg.kit.bow}, so every plugin shares the table without sharing an enum.
 */
public final class Unlocks {

    private final Database db;

    public Unlocks(Database db) {
        this.db = db;
    }

    public boolean owns(UUID player, String item) {
        return db.queryOne("SELECT 1 FROM bc_unlocks WHERE player_uuid = ? AND item = ?", row -> true, player, item).isPresent();
    }

    /** The full item keys the player owns under a namespace prefix such as {@code lobby.head.}. */
    public Set<String> owned(UUID player, String prefix) {
        return owned(player, List.of(prefix));
    }

    public Set<String> owned(UUID player, Collection<String> prefixes) {
        return Set.copyOf(db.queryList("SELECT item FROM bc_unlocks WHERE player_uuid = ? AND item ^@ ANY(?)",
                row -> row.getString("item"), player, prefixes.toArray(String[]::new)));
    }

    /** Returns false if the player already owned the item. */
    public boolean unlock(UUID player, String item) {
        return db.update("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, ?) ON CONFLICT DO NOTHING", player, item) > 0;
    }

    /** Unlocks every player's items in one statement and returns those each player did not own yet. */
    public Map<UUID, Set<String>> unlock(Map<UUID, ? extends Collection<String>> items) {
        var players = new ArrayList<UUID>();
        var keys = new ArrayList<String>();
        var byPlayer = new TreeMap<UUID, Collection<String>>(Sql.LOCK_ORDER);
        byPlayer.putAll(items);
        byPlayer.forEach((player, wanted) -> wanted.stream().sorted().forEach(item -> {
            players.add(player);
            keys.add(item);
        }));
        var fresh = new HashMap<UUID, Set<String>>();
        if (keys.isEmpty()) {
            return fresh;
        }
        db.queryList("INSERT INTO bc_unlocks (player_uuid, item) SELECT * FROM unnest(?, ?::text[]) ON CONFLICT DO NOTHING "
                        + "RETURNING player_uuid, item",
                row -> Map.entry(row.getObject("player_uuid", UUID.class), row.getString("item")),
                new Sql.UuidArray(players), keys.toArray(String[]::new))
                .forEach(unlocked -> fresh.computeIfAbsent(unlocked.getKey(), ignored -> new HashSet<>()).add(unlocked.getValue()));
        return fresh;
    }

    void revoke(UUID player, String item) {
        db.update("DELETE FROM bc_unlocks WHERE player_uuid = ? AND item = ?", player, item);
    }
}
