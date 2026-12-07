package me.blockcraft.common.moderation;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.player.PlayerReference;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every timestamp is written and compared on the database clock, so the proxy's and the game servers' clocks never
 * shift an expiry. The issuer is stored by account and by the
 * name it had at the time; the console has only a name.
 */
public final class PunishmentRepository {

    static final String COLUMNS = "id, player_uuid, type, reason, issuer, issuer_uuid, created_at, expires_at, revoked_at, "
            + "revoked_by, revoked_by_uuid";
    static final String ACTIVE = "revoked_at IS NULL AND (expires_at IS NULL OR expires_at > NOW())";
    private static final String INSERT = "INSERT INTO bc_punishments (player_uuid, type, reason, issuer, issuer_uuid, expires_at) "
            + "VALUES (?, ?, ?, ?, ?, NOW() + make_interval(secs => ?))";
    private static final String ACTIVE_OF_TYPE = "SELECT " + COLUMNS + " FROM bc_punishments WHERE player_uuid = ? AND type = ? AND "
            + ACTIVE + " ORDER BY id DESC LIMIT 1";
    private static final String REVOKE = "UPDATE bc_punishments SET revoked_at = NOW(), revoked_by = ?, revoked_by_uuid = ? "
            + "WHERE player_uuid = ? AND type = ? AND " + ACTIVE;

    private final Database db;

    public PunishmentRepository(Database db) {
        this.db = db;
    }

    public Optional<Punishment> active(UUID player, PunishmentType type) {
        return db.queryOne(ACTIVE_OF_TYPE, PunishmentRepository::map, player, type.name());
    }

    public Optional<Punishment> activeBan(UUID player) {
        return active(player, PunishmentType.BAN);
    }

    /** Fails once the database takes longer than {@code readLimit} to answer, for a caller that must not wait longer. */
    public Optional<Punishment> activeBan(UUID player, Duration readLimit) {
        return db.bounded(readLimit, sql -> sql.queryOne(ACTIVE_OF_TYPE, PunishmentRepository::map, player, PunishmentType.BAN.name()));
    }

    public Optional<Punishment> activeMute(UUID player) {
        return active(player, PunishmentType.MUTE);
    }

    public void ban(UUID player, String reason, PlayerReference issuer, Optional<Duration> duration) {
        create(player, PunishmentType.BAN, reason, issuer, duration);
    }

    public void mute(UUID player, String reason, PlayerReference issuer, Optional<Duration> duration) {
        create(player, PunishmentType.MUTE, reason, issuer, duration);
    }

    public void create(UUID player, PunishmentType type, String reason, PlayerReference issuer, Optional<Duration> duration) {
        db.update(INSERT, player, type.name(), reason, issuer.name(), uuidOf(issuer), duration.map(Duration::toSeconds).orElse(null));
    }

    /** Ends every active punishment of that type; returns false if there was none. */
    public boolean revoke(UUID player, PunishmentType type, PlayerReference revokedBy) {
        return db.update(REVOKE, revokedBy.name(), uuidOf(revokedBy), player, type.name()) > 0;
    }

    /**
     * Ends the active punishment of that type and stores the new one in one transaction, so a failure in between
     * leaves the old one standing; returns whether there was one to end.
     */
    public boolean replace(UUID player, PunishmentType type, String reason, PlayerReference issuer, Optional<Duration> duration) {
        return db.transaction(sql -> {
            boolean ended = sql.update(REVOKE, issuer.name(), uuidOf(issuer), player, type.name()) > 0;
            sql.update(INSERT, player, type.name(), reason, issuer.name(), uuidOf(issuer),
                    duration.map(Duration::toSeconds).orElse(null));
            return ended;
        });
    }

    public List<Punishment> history(UUID player, PunishmentType type) {
        return db.queryList("SELECT " + COLUMNS + " FROM bc_punishments WHERE player_uuid = ? AND type = ? ORDER BY id DESC",
                PunishmentRepository::map, player, type.name());
    }

    /** The newest active punishments of that type, at most {@code limit}. */
    public List<Punishment> listActive(PunishmentType type, int limit) {
        return db.queryList("SELECT " + COLUMNS + " FROM bc_punishments WHERE type = ? AND " + ACTIVE + " ORDER BY id DESC LIMIT ?",
                PunishmentRepository::map, type.name(), limit);
    }

    public int countActive(PunishmentType type) {
        return db.queryOne("SELECT COUNT(*) FROM bc_punishments WHERE type = ? AND " + ACTIVE, row -> row.getInt(1), type.name()).orElse(0);
    }

    static Punishment map(ResultSet row) throws SQLException {
        return new Punishment(
                row.getLong("id"),
                row.getObject("player_uuid", UUID.class),
                PunishmentType.valueOf(row.getString("type")),
                row.getString("reason"),
                reference(row, "issuer", "issuer_uuid"),
                row.getTimestamp("created_at").toInstant(),
                instant(row, "expires_at"),
                instant(row, "revoked_at"),
                row.getString("revoked_by") == null ? Optional.empty() : Optional.of(reference(row, "revoked_by", "revoked_by_uuid")));
    }

    static PlayerReference reference(ResultSet row, String nameColumn, String uuidColumn) throws SQLException {
        return new PlayerReference(row.getString(nameColumn), Optional.ofNullable(row.getObject(uuidColumn, UUID.class)));
    }

    static UUID uuidOf(PlayerReference reference) {
        return reference.uuid().orElse(null);
    }

    private static Optional<Instant> instant(ResultSet row, String column) throws SQLException {
        return Optional.ofNullable(row.getTimestamp(column)).map(Timestamp::toInstant);
    }
}
