package me.blockcraft.common.shop;

import me.blockcraft.common.db.Database;

import java.util.UUID;

public final class UnlockRewards {

    private final Database db;

    public UnlockRewards(Database db) {
        this.db = db;
    }

    public boolean grant(UUID player, String name, String item, int coins) {
        return db.transaction(connection -> {
            try (var unlock = connection.prepareStatement("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, ?) ON CONFLICT DO NOTHING")) {
                unlock.setString(1, player.toString());
                unlock.setString(2, item);
                if (unlock.executeUpdate() == 0) {
                    return false;
                }
            }
            if (coins > 0) {
                try (var credit = connection.prepareStatement("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, ?, ?) "
                        + "ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, COINS = VCOINS.COINS + EXCLUDED.COINS")) {
                    credit.setString(1, player.toString());
                    credit.setString(2, name);
                    credit.setInt(3, coins);
                    credit.executeUpdate();
                }
            }
            return true;
        });
    }
}
