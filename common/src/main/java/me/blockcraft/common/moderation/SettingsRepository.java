package me.blockcraft.common.moderation;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class SettingsRepository {

    private final Database db;

    public SettingsRepository(Database db) {
        this.db = db;
    }

    public Optional<String> get(Setting setting) {
        return db.queryOne("SELECT value FROM bc_settings WHERE key = ?", row -> row.getString("value"), setting.key());
    }

    /** The stored values of {@code wanted} in one statement; a setting without a row is left out. */
    public Map<Setting, String> get(Set<Setting> wanted) {
        var values = new EnumMap<Setting, String>(Setting.class);
        db.queryList("SELECT key, value FROM bc_settings WHERE key = ANY(?)", row -> Map.entry(row.getString("key"), row.getString("value")),
                        new Sql.TextArray(wanted.stream().map(Setting::key).toList()))
                .forEach(row -> wanted.stream().filter(setting -> setting.key().equals(row.getKey()))
                        .forEach(setting -> values.put(setting, row.getValue())));
        return values;
    }

    public void set(Setting setting, String value) {
        db.update("INSERT INTO bc_settings (key, value) VALUES (?, ?) ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value",
                setting.key(), value);
    }

    public void clear(Setting setting) {
        db.update("DELETE FROM bc_settings WHERE key = ?", setting.key());
    }

    public boolean isEnabled(Setting setting) {
        return get(setting).map(Boolean::parseBoolean).orElse(false);
    }

    public void setEnabled(Setting setting, boolean enabled) {
        set(setting, Boolean.toString(enabled));
    }
}
