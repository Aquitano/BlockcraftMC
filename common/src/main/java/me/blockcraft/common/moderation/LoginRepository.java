package me.blockcraft.common.moderation;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.nick.NickRepository;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.settings.PlayerSettingRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * The proxy's database work for a login, in two statements: the gate every authenticated login passes, refused or
 * not, and the profile of a login that was let in.
 */
public final class LoginRepository {

    /** {@code bannedAlt}: a banned account used the address within the retention window. */
    public record Gate(Optional<Punishment> ban, boolean bannedAlt) {
    }

    /**
     * The player's row after the login touched it, and what the proxy keeps about an online player. {@code joinNumber}
     * is set for a first join only; {@code ogThanked} when this login thanked the player for the OG tag.
     */
    public record Profile(boolean firstJoin, Instant firstSeen, boolean firstSeenVerified, OptionalInt joinNumber,
                          boolean ogThanked, Map<PlayerSetting, String> settings, Set<UUID> ignored, boolean vanished,
                          Optional<Nick> nick, Optional<String> rejoinServer) {
    }

    /** What the lobby's chat-tag menu calls the OG tag on Paper. */
    private static final String OG_TAG = "tag.og";

    private static final String GATE = """
            WITH login AS (SELECT ?::uuid AS player, ?::bytea AS address, ?::bigint AS retention_seconds),
            seen AS (
                INSERT INTO bc_player_addresses (player_uuid, address_hash, first_seen, last_seen)
                SELECT player, address, NOW(), NOW() FROM login
                ON CONFLICT (player_uuid, address_hash) DO UPDATE SET last_seen = NOW()
            )
            SELECT ban.*, EXISTS (
                SELECT 1 FROM bc_player_addresses other
                WHERE other.address_hash = login.address AND other.player_uuid <> login.player
                    AND other.last_seen > NOW() - make_interval(secs => login.retention_seconds)
                    AND %s
            ) AS banned_alt
            FROM login LEFT JOIN LATERAL (
                SELECT %s FROM bc_punishments WHERE player_uuid = login.player AND type = 'BAN' AND %s ORDER BY id DESC LIMIT 1
            ) ban ON TRUE""".formatted(PlayerAddressRepository.active("other.player_uuid", PunishmentType.BAN), PunishmentRepository.COLUMNS,
                    PunishmentRepository.ACTIVE);

    /**
     * A new player takes the counter's number while holding its row, so simultaneous newcomers queue for it, and the
     * counter only moves when the insert went through; a second login of the same newcomer finds the row and leaves
     * the number alone. A returning player never touches the counter.
     */
    private static final String PROFILE = """
            WITH login AS (SELECT ?::uuid AS player, ?::citext AS name),
            upserted AS (
                INSERT INTO bc_players (uuid, name, first_seen, last_seen, first_seen_verified, join_number)
                SELECT player, name, NOW(), NOW(), TRUE, (
                    SELECT next_number FROM bc_join_counter
                    WHERE id = 1 AND NOT EXISTS (SELECT 1 FROM bc_players WHERE uuid = login.player)
                    FOR UPDATE)
                FROM login
                ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name, last_seen = NOW()
                RETURNING xmax = 0 AS inserted, first_seen, first_seen_verified, join_number
            ),
            counted AS (
                UPDATE bc_join_counter SET next_number = next_number + 1
                WHERE id = 1 AND EXISTS (SELECT 1 FROM upserted WHERE inserted AND join_number IS NOT NULL)
            ),
            og AS (
                INSERT INTO bc_unlocks (player_uuid, item)
                SELECT player, 'tag.og.thanked' FROM login
                WHERE EXISTS (SELECT 1 FROM bc_unlocks WHERE player_uuid = login.player AND item = ?)
                ON CONFLICT DO NOTHING
                RETURNING 1
            ),
            welcome AS (
                INSERT INTO bc_player_settings (player_uuid, setting, value)
                SELECT player, ?, 'pending' FROM login WHERE EXISTS (SELECT 1 FROM upserted WHERE inserted)
                ON CONFLICT DO NOTHING
            )
            SELECT upserted.*, EXISTS (SELECT 1 FROM og) AS og_thanked,
                ARRAY(SELECT setting FROM bc_player_settings WHERE player_uuid = login.player ORDER BY setting) AS setting_keys,
                ARRAY(SELECT value FROM bc_player_settings WHERE player_uuid = login.player ORDER BY setting) AS setting_values,
                ARRAY(SELECT ignored_uuid FROM bc_ignores WHERE player_uuid = login.player) AS ignored,
                EXISTS (SELECT 1 FROM bc_vanished WHERE player_uuid = login.player) AS vanished,
                nick.nick, nick.skin_owner, nick.rank_group,
                (SELECT server_name FROM bc_rejoins WHERE player_uuid = login.player AND until_at > CURRENT_TIMESTAMP) AS rejoin_server
            FROM login CROSS JOIN upserted LEFT JOIN bc_nicks nick ON nick.player_uuid = login.player""";

    private final Database db;

    public LoginRepository(Database db) {
        this.db = db;
    }

    /**
     * Records the address, refused logins included, so a banned account's attempts still link it to its alts. Fails
     * once the database takes longer than {@code readLimit} to answer.
     */
    public Gate gate(UUID player, byte[] addressHash, Duration altRetention, Duration readLimit) {
        return db.bounded(readLimit, sql -> sql.queryOne(GATE, row -> new Gate(
                row.getObject("id") == null ? Optional.empty() : Optional.of(PunishmentRepository.map(row)),
                row.getBoolean("banned_alt")), player, addressHash, altRetention.toSeconds()).orElseThrow());
    }

    /** Remembers the player under their current name; {@code first_seen} keeps what the first login wrote. */
    public Profile profile(UUID player, String name) {
        return db.queryOne(PROFILE, row -> {
            boolean inserted = row.getBoolean("inserted");
            var joinNumber = row.getObject("join_number", Integer.class);
            return new Profile(inserted, row.getTimestamp("first_seen").toInstant(), row.getBoolean("first_seen_verified"),
                    inserted && joinNumber != null ? OptionalInt.of(joinNumber) : OptionalInt.empty(),
                    row.getBoolean("og_thanked"), PlayerSettingRepository.fromArrays(row),
                    Set.of((UUID[]) row.getArray("ignored").getArray()), row.getBoolean("vanished"),
                    NickRepository.worn(row),
                    Optional.ofNullable(row.getString("rejoin_server")));
        }, player, name, OG_TAG, PlayerSetting.WELCOME.key()).orElseThrow();
    }
}
