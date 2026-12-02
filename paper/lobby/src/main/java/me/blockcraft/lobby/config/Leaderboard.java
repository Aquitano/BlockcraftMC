package me.blockcraft.lobby.config;

import me.blockcraft.api.game.Stat;
import me.blockcraft.api.game.StatsTable;

/** One leaderboard hologram: the game whose name, icon and stats table it shows. */
public record Leaderboard(StatsTable game, Stat stat) {
}
