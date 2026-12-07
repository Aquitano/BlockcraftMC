package me.blockcraft.common.moderation;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.player.PlayerReference;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class WarnRepository {

    private final Database db;

    public WarnRepository(Database db) {
        this.db = db;
    }

    private static final String COUNT = "SELECT COUNT(*) FROM bc_warns WHERE player_uuid = ?";

    /**
     * Returns the player's warn count after adding, from the same transaction, so a failure stores nothing. Warns of
     * one player take turns until commit, so two at once count each other and only the one reaching the limit sees it.
     */
    public int add(UUID player, Optional<String> reason, PlayerReference issuer) {
        return db.transaction(sql -> {
            sql.queryOne("SELECT pg_advisory_xact_lock(hashtext('bc_warns'), hashtext(?::text))", row -> true, player);
            sql.update("INSERT INTO bc_warns (player_uuid, reason, issuer, issuer_uuid, created_at) VALUES (?, ?, ?, ?, NOW())",
                    player, reason.orElse(null), issuer.name(), PunishmentRepository.uuidOf(issuer));
            return sql.queryOne(COUNT, row -> row.getInt(1), player).orElse(0);
        });
    }

    public int count(UUID player) {
        return db.queryOne(COUNT, row -> row.getInt(1), player).orElse(0);
    }

    /** Oldest first, like strikes. */
    public List<Warn> list(UUID player) {
        return db.queryList("SELECT id, player_uuid, reason, issuer, issuer_uuid, created_at FROM bc_warns WHERE player_uuid = ? ORDER BY id ASC",
                WarnRepository::map, player);
    }

    /** Returns how many warns were removed. */
    public int clear(UUID player) {
        return db.update("DELETE FROM bc_warns WHERE player_uuid = ?", player);
    }

    public void clearAll() {
        db.update("DELETE FROM bc_warns");
    }

    public List<WarnCount> counts() {
        return db.queryList("SELECT w.player_uuid, COALESCE(p.name, w.player_uuid::text) AS name, COUNT(*) AS warns "
                        + "FROM bc_warns w LEFT JOIN bc_players p ON p.uuid = w.player_uuid "
                        + "GROUP BY w.player_uuid, p.name ORDER BY warns DESC, w.player_uuid",
                row -> new WarnCount(row.getObject("player_uuid", UUID.class), row.getString("name"), row.getInt("warns")));
    }

    private static Warn map(ResultSet row) throws SQLException {
        var issuer = row.getString("issuer") == null
                ? Optional.<PlayerReference>empty()
                : Optional.of(PunishmentRepository.reference(row, "issuer", "issuer_uuid"));
        return new Warn(row.getLong("id"), row.getObject("player_uuid", UUID.class), Optional.ofNullable(row.getString("reason")),
                issuer, row.getTimestamp("created_at").toInstant());
    }
}
