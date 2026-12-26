package me.blockcraft.lobby.daily;

import me.blockcraft.common.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** {@code bc_daily_rewards}: per player the streak day of the last claim and its date. Blocking. */
public final class DailyRewardTable {

    private static final String LAST_CLAIM = "SELECT streak, last_claim FROM bc_daily_rewards WHERE player_uuid = ?";

    private final Database db;
    private final DailyRewards rewards;

    public DailyRewardTable(Database db, DailyRewards rewards) {
        this.db = db;
        this.rewards = rewards;
    }

    public DailyRewards.Today today(UUID player, LocalDate today) {
        return rewards.today(db.queryOne(LAST_CLAIM, DailyRewardTable::claimed, player), today);
    }

    /**
     * Pays today's reward and moves the streak on in one statement, which only claims while the row still holds the
     * claim the reward was judged on; a second lobby claiming at the same moment waits for the first one's row lock and
     * then finds the day taken. Empty when it already was.
     */
    public Optional<DailyRewards.Today> claim(UUID player, String name, LocalDate today) {
        var last = db.queryOne(LAST_CLAIM, DailyRewardTable::claimed, player);
        var reward = rewards.today(last, today);
        if (reward.claimed()) {
            return Optional.empty();
        }
        boolean claimed = db.queryOne("WITH claim AS (INSERT INTO bc_daily_rewards (player_uuid, streak, last_claim) VALUES (?, ?, ?) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET streak = EXCLUDED.streak, last_claim = EXCLUDED.last_claim "
                        + "WHERE bc_daily_rewards.last_claim IS NOT DISTINCT FROM ?::date RETURNING player_uuid), "
                        + "paid AS (INSERT INTO VCOINS (UUID, NAME, COINS) SELECT player_uuid, ?, ? FROM claim WHERE ? > 0 "
                        + "ON CONFLICT (UUID) DO UPDATE SET NAME = EXCLUDED.NAME, COINS = VCOINS.COINS + EXCLUDED.COINS) "
                        + "SELECT EXISTS (SELECT 1 FROM claim)",
                row -> row.getBoolean(1), player, reward.streak(), today, last.map(DailyRewards.Claimed::day).orElse(null),
                name, reward.coins(), reward.coins()).orElse(false);
        return claimed ? Optional.of(reward) : Optional.empty();
    }

    private static DailyRewards.Claimed claimed(ResultSet row) throws SQLException {
        var day = row.getObject("last_claim", LocalDate.class);
        return day == null ? null : new DailyRewards.Claimed(row.getInt("streak"), day);
    }
}
