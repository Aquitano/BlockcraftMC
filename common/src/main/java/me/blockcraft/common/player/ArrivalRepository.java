package me.blockcraft.common.player;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.nick.NickRepository;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.settings.PlayerSettingRepository;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A Paper server's database work for a player arriving on it, in one statement during the pre-login. */
public final class ArrivalRepository {

    /** What the database held about the player as they arrived; {@code staffInventory} only when it belongs to this server. */
    public record Arrival(boolean vanished, boolean frozen, Optional<byte[]> staffInventory, Map<PlayerSetting, String> settings,
                          long xp, Set<UUID> ignored, Optional<Nick> nick) {
    }

    private static final String ARRIVE = """
            WITH login AS (SELECT ?::uuid AS player, ?::citext AS name, ?::int AS starting_coins, ?::varchar AS server),
            account AS (
                INSERT INTO vcoins (uuid, name, coins) SELECT player, name, starting_coins FROM login
                ON CONFLICT (uuid) DO UPDATE SET name = EXCLUDED.name WHERE vcoins.name::text IS DISTINCT FROM EXCLUDED.name::text
            )
            SELECT EXISTS (SELECT 1 FROM bc_vanished WHERE player_uuid = login.player) AS vanished,
                EXISTS (SELECT 1 FROM bc_frozen WHERE player_uuid = login.player) AS frozen,
                (SELECT contents FROM bc_staff_inventories WHERE player_uuid = login.player AND server IN (login.server, '')) AS staff_inventory,
                ARRAY(SELECT setting FROM bc_player_settings WHERE player_uuid = login.player ORDER BY setting) AS setting_keys,
                ARRAY(SELECT value FROM bc_player_settings WHERE player_uuid = login.player ORDER BY setting) AS setting_values,
                COALESCE((SELECT xp FROM bc_xp WHERE player_uuid = login.player), 0) AS xp,
                ARRAY(SELECT ignored_uuid FROM bc_ignores WHERE player_uuid = login.player) AS ignored,
                nick.nick, nick.skin_owner, nick.rank_group
            FROM login LEFT JOIN bc_nicks nick ON nick.player_uuid = login.player""";

    private final Database db;
    private final String server;

    /** {@code server}: this server's name, under which staff mode keeps the inventories it holds. */
    public ArrivalRepository(Database db, String server) {
        this.db = db;
        this.server = server;
    }

    /** Opens the coin account with {@code startingCoins} on first sight, and otherwise refreshes its name. */
    public Arrival arrive(UUID player, String name, int startingCoins) {
        return db.queryOne(ARRIVE, row -> new Arrival(row.getBoolean("vanished"), row.getBoolean("frozen"),
                Optional.ofNullable(row.getBytes("staff_inventory")), PlayerSettingRepository.fromArrays(row), row.getLong("xp"),
                Set.of((UUID[]) row.getArray("ignored").getArray()), NickRepository.worn(row)),
                player, name, startingCoins, server).orElseThrow();
    }
}
