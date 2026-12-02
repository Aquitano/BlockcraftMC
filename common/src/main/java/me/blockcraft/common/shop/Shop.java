package me.blockcraft.common.shop;

import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.Database;

import java.util.Optional;
import java.util.UUID;

/** A purchase commits the unlock and payment together, including when different backends sell concurrently. */
public final class Shop {

    public enum Outcome {
        BOUGHT,
        ALREADY_OWNED,
        NOT_ENOUGH_COINS
    }

    /** {@code balance} is the coins after the purchase, or the unchanged balance when nothing was bought. */
    public record Purchase(Outcome outcome, int balance) {

        public boolean bought() {
            return outcome == Outcome.BOUGHT;
        }
    }

    private final Database db;

    public Shop(Database db) {
        this.db = db;
    }

    /** Blocking; call it through the platform's async task helper. The coin row is locked for the whole purchase. */
    public Purchase buy(UUID player, String name, String item, int price) {
        if (price < 0 || item.isBlank() || item.length() > 64) {
            throw new IllegalArgumentException("Invalid purchase");
        }
        return db.transaction(sql -> {
            Optional<Integer> account = sql.queryOne("SELECT COINS FROM VCOINS WHERE UUID = ? FOR UPDATE", row -> row.getInt(1), player.toString());
            int balance = account.orElse(0);
            if (sql.queryOne("SELECT 1 FROM bc_unlocks WHERE player_uuid = ? AND item = ?", row -> true, player.toString(), item).isPresent()) {
                return new Purchase(Outcome.ALREADY_OWNED, balance);
            }
            if (account.isEmpty() || balance < price) {
                return new Purchase(Outcome.NOT_ENOUGH_COINS, balance);
            }
            if (sql.update("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, ?) ON CONFLICT DO NOTHING", player.toString(), item) == 0) {
                return new Purchase(Outcome.ALREADY_OWNED, balance);
            }
            CoinsRepository.add(sql, player, name, -price);
            return new Purchase(Outcome.BOUGHT, balance - price);
        });
    }
}
