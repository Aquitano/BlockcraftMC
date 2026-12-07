package me.blockcraft.common.settings;

import me.blockcraft.common.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@code bc_player_settings}: one row per player and setting, absent while the player still has the default. */
public final class PlayerSettingRepository {

    private final Database db;

    public PlayerSettingRepository(Database db) {
        this.db = db;
    }

    /**
     * The settings a row lists as {@code setting_keys} and {@code setting_values}, two arrays in the same order, as a login
     * reads them together with everything else; a key this build does not know is skipped.
     */
    public static Map<PlayerSetting, String> fromArrays(ResultSet row) throws SQLException {
        var keys = (String[]) row.getArray("setting_keys").getArray();
        var values = (String[]) row.getArray("setting_values").getArray();
        var stored = new EnumMap<PlayerSetting, String>(PlayerSetting.class);
        for (int i = 0; i < keys.length; i++) {
            var value = values[i];
            PlayerSetting.byKey(keys[i]).ifPresent(setting -> stored.put(setting, value));
        }
        return stored;
    }

    public Optional<String> get(UUID player, PlayerSetting setting) {
        return db.queryOne("SELECT value FROM bc_player_settings WHERE player_uuid = ? AND setting = ?",
                row -> row.getString("value"), player, setting.key());
    }

    public void set(UUID player, PlayerSetting setting, String value) {
        db.update("INSERT INTO bc_player_settings (player_uuid, setting, value) VALUES (?, ?, ?) "
                + "ON CONFLICT (player_uuid, setting) DO UPDATE SET value = EXCLUDED.value", player, setting.key(), value);
    }

    public void clear(UUID player, PlayerSetting setting) {
        db.update("DELETE FROM bc_player_settings WHERE player_uuid = ? AND setting = ?", player, setting.key());
    }
}
