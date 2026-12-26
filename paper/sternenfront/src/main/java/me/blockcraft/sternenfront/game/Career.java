package me.blockcraft.sternenfront.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.game.RoundTally.Deed;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** A fighter's rank across rounds, from every battle point they have ever earned, and their best round. */
public final class Career {

    record Standing(long points, int bestRound) { }

    record Earned(String name, int points) { }

    private final Plugin plugin;
    private final Messages messages;
    private final Database db;
    private final List<Long> ranks;

    public Career(Plugin plugin, Messages messages, Database db, List<Long> ranks) {
        this.plugin = plugin;
        this.messages = messages;
        this.db = db;
        this.ranks = ranks;
    }

    /** The highest rank that {@code points} reach. */
    static int rankOf(long points, List<Long> ranks) {
        int rank = 0;
        for (int index = 0; index < ranks.size(); index++) {
            if (points >= ranks.get(index)) {
                rank = index;
            }
        }
        return rank;
    }

    private Standing read(UUID player) {
        return db.queryOne("SELECT points, best_round FROM bc_sternenfront_career WHERE player_uuid = ?",
                row -> new Standing(row.getLong("points"), row.getInt("best_round")), player).orElse(new Standing(0, 0));
    }

    /**
     * Adds every fighter's round in one statement and returns what each stood at before it, a newcomer at nothing. The
     * final {@code SELECT} reads the table as it was, since every part of one statement shares its snapshot.
     */
    Map<UUID, Standing> bank(Map<UUID, Earned> round) {
        var fighters = round.keySet().stream().sorted(Sql.LOCK_ORDER).toList();
        return db.queryList("WITH fought (player_uuid, name, points) AS (SELECT * FROM unnest(?, ?, ?::int[])), "
                        + "banked AS (INSERT INTO bc_sternenfront_career (player_uuid, name, points, best_round) "
                        + "SELECT player_uuid, name, points, points FROM fought ON CONFLICT (player_uuid) DO UPDATE SET name = EXCLUDED.name, "
                        + "points = bc_sternenfront_career.points + EXCLUDED.points, "
                        + "best_round = GREATEST(bc_sternenfront_career.best_round, EXCLUDED.best_round)) "
                        + "SELECT player_uuid, COALESCE(career.points, 0) AS points, COALESCE(career.best_round, 0) AS best_round "
                        + "FROM fought LEFT JOIN bc_sternenfront_career career USING (player_uuid)",
                        row -> Map.entry(row.getObject("player_uuid", UUID.class), new Standing(row.getLong("points"), row.getInt("best_round"))),
                        new Sql.UuidArray(fighters), new Sql.TextArray(fighters.stream().map(id -> round.get(id).name()).toList()),
                        fighters.stream().mapToInt(id -> round.get(id).points()).toArray())
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    void greet(Player player) {
        var id = player.getUniqueId();
        Tasks.async(plugin, () -> read(id), standing -> {
            if (player.isOnline()) {
                player.sendMessage(standing(standing.points(), PaperLanguage.messages(messages, player)));
            }
        }, () -> { });
    }

    /** Banks the round for everyone who fought in it and tells those still here what it came to. */
    void close(Map<UUID, RoundTally.Line> lines) {
        var round = new HashMap<UUID, Earned>();
        lines.forEach((id, line) -> {
            var name = Bukkit.getOfflinePlayer(id).getName();
            if (name != null && line.points() > 0) {
                round.put(id, new Earned(name, line.points()));
            }
        });
        if (round.isEmpty()) {
            return;
        }
        var fought = Map.copyOf(lines);
        Tasks.async(plugin, BlockcraftApi.get().writes().retrying(() -> bank(round)), before -> before.forEach((id, standing) ->
                Optional.ofNullable(Bukkit.getPlayer(id)).ifPresent(player -> report(player, fought.get(id), standing))), () -> { });
    }

    private void report(Player player, RoundTally.Line line, Standing before) {
        var localized = PaperLanguage.messages(messages, player);
        player.sendMessage(localized.get("career.battle", Formatter.number("points", line.points()),
                Formatter.number("kills", line.count(Deed.KILL)), Formatter.number("headshots", line.count(Deed.HEADSHOT)),
                Formatter.number("captures", line.count(Deed.CAPTURE))));
        if (before.bestRound() > 0 && line.points() > before.bestRound()) {
            player.sendMessage(localized.get("career.record", Formatter.number("best", before.bestRound())));
        }
        long total = before.points() + line.points();
        if (rankOf(total, ranks) > rankOf(before.points(), ranks)) {
            player.sendMessage(localized.get("career.promoted", Placeholder.component("rank", rankName(total, localized))));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.8f, 1);
        }
        player.sendMessage(standing(total, localized));
    }

    private Component rankName(long points, Messages messages) {
        return messages.get("career.rank." + rankOf(points, ranks));
    }

    private Component standing(long points, Messages messages) {
        int rank = rankOf(points, ranks);
        return rank + 1 < ranks.size()
                ? messages.get("career.standing", Placeholder.component("rank", rankName(points, messages)),
                Formatter.number("points", points), Formatter.number("next", ranks.get(rank + 1)))
                : messages.get("career.top", Placeholder.component("rank", rankName(points, messages)), Formatter.number("points", points));
    }
}
