package me.blockcraft.common.moderation;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.player.PlayerReference;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** Players frozen by staff; the flag follows them across servers until a staff member lifts it. */
public final class FreezeRepository {

    private static final String ISSUER = "SELECT issuer, issuer_uuid FROM bc_frozen WHERE player_uuid = ?";

    private final Database db;

    public FreezeRepository(Database db) {
        this.db = db;
    }

    public Optional<PlayerReference> issuer(UUID player) {
        return db.queryOne(ISSUER, FreezeRepository::toIssuer, player);
    }

    /** Fails once the database takes longer than {@code readLimit} to answer, for a caller that must not wait longer. */
    public Optional<PlayerReference> issuer(UUID player, Duration readLimit) {
        return db.bounded(readLimit, sql -> sql.queryOne(ISSUER, FreezeRepository::toIssuer, player));
    }

    private static PlayerReference toIssuer(ResultSet row) throws SQLException {
        return PunishmentRepository.reference(row, "issuer", "issuer_uuid");
    }

    public void freeze(UUID player, PlayerReference issuer) {
        db.update("INSERT INTO bc_frozen (player_uuid, issuer, issuer_uuid) VALUES (?, ?, ?) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET issuer = EXCLUDED.issuer, issuer_uuid = EXCLUDED.issuer_uuid, since = NOW()",
                player, issuer.name(), PunishmentRepository.uuidOf(issuer));
    }

    public void unfreeze(UUID player) {
        db.update("DELETE FROM bc_frozen WHERE player_uuid = ?", player);
    }
}
