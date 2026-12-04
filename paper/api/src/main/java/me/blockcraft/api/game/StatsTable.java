package me.blockcraft.api.game;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Every game's legacy stats table, which the baseline migration creates; configs name a game by its {@link #key}. */
public enum StatsTable {
    QUICKSG("qsg_stats"),
    EMERALDRUSH("em_stats"),
    DUELL("duell_stats"),
    BEDWARS("bw_stats"),
    MLGRUSH("mlgrush_stats"),
    KNOCKBACKFFA("knockbackffa_stats"),
    ZOMBIES("bc_zombies_stats"),
    CORES("bc_cores_stats"),
    STERNENFRONT("bc_sternenfront_stats"),
    ENDERGAMES("bc_endergames_stats"),
    TTT("bc_ttt_stats"),
    SKYWARS("bc_skywars_stats"),
    STORY("bc_story_stats");

    final String table;

    StatsTable(String table) {
        this.table = table;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<StatsTable> byKey(String key) {
        return Arrays.stream(values()).filter(game -> game.key().equals(key)).findFirst();
    }
}
