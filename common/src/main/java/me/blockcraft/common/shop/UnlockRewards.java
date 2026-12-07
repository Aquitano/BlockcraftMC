package me.blockcraft.common.shop;

import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.UUID;

public final class UnlockRewards {

    private final Database db;

    public UnlockRewards(Database db) {
        this.db = db;
    }

    public boolean grant(UUID player, String name, String item, int coins) {
        return db.transaction(sql -> grant(sql, player, name, item, coins));
    }

    /** Within a caller's transaction, so the grant commits or rolls back with the rest of its work. */
    public static boolean grant(Sql sql, UUID player, String name, String item, int coins) {
        if (sql.update("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, ?) ON CONFLICT DO NOTHING", player, item) == 0) {
            return false;
        }
        if (coins > 0) {
            CoinsRepository.add(sql, player, name, coins);
        }
        return true;
    }
}
