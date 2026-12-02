package me.blockcraft.api.shop;

import me.blockcraft.common.db.Database;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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
        return db.queryOne("SELECT 1 FROM bc_unlocks WHERE player_uuid = ? AND item = ?", row -> true, player.toString(), item).isPresent();
    }

    /** The full item keys the player owns under a namespace prefix such as {@code lobby.head.}. */
    public Set<String> owned(UUID player, String prefix) {
        return db.queryList("SELECT item FROM bc_unlocks WHERE player_uuid = ? AND item LIKE ?", row -> row.getString("item"),
                        player.toString(), escapeLike(prefix) + "%").stream()
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Returns false if the player already owned the item. */
    public boolean unlock(UUID player, String item) {
        return db.update("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, ?) ON CONFLICT DO NOTHING", player.toString(), item) > 0;
    }

    void revoke(UUID player, String item) {
        db.update("DELETE FROM bc_unlocks WHERE player_uuid = ? AND item = ?", player.toString(), item);
    }


    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
