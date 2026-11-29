package me.blockcraft.common.anticheat;

import me.blockcraft.common.db.Database;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class AnticheatEvidenceRepository {

    public record Entry(long id, AnticheatEvidence evidence, boolean replayPublished) { }

    /** A check that flagged {@code players} distinct players on these servers. */
    public record Burst(String check, int players, List<String> servers) { }

    private record Participant(UUID replay, UUID player) { }

    private final Database db;

    public AnticheatEvidenceRepository(Database db) {
        this.db = db;
    }

    public void append(AnticheatEvidence evidence) {
        String name = db.queryOne("SELECT name FROM bc_players WHERE uuid = ?", row -> row.getString(1),
                evidence.player().toString()).orElse(evidence.name());
        db.update("INSERT INTO bc_anticheat_evidence (player_uuid, player_name, server, recorded_at, check_name, "
                        + "description, violations, verbose, replay_uuid, replay_tick) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                evidence.player().toString(), name, evidence.server(), Timestamp.from(evidence.recordedAt()),
                evidence.check(), evidence.description(), evidence.violations(), evidence.verbose(),
                evidence.replay().map(replay -> replay.id().toString()).orElse(null),
                evidence.replay().map(AnticheatEvidence.Replay::tick).orElse(null));
    }

    public void prune(int days, int maximum) {
        db.update("DELETE FROM bc_anticheat_evidence WHERE recorded_at < CURRENT_TIMESTAMP - INTERVAL ? DAY", days);
        db.queryOne("SELECT id FROM bc_anticheat_evidence ORDER BY id DESC LIMIT 1 OFFSET ?",
                row -> row.getLong(1), maximum - 1).ifPresent(oldest ->
                db.update("DELETE FROM bc_anticheat_evidence WHERE id < ?", oldest));
    }

    /** Checks that flagged at least {@code players} distinct players since then, which points at a false positive. */
    public List<Burst> bursts(Instant since, int players) {
        return db.queryList("SELECT check_name, COUNT(DISTINCT player_uuid) AS players, "
                        + "GROUP_CONCAT(DISTINCT server ORDER BY server) AS servers FROM bc_anticheat_evidence "
                        + "WHERE recorded_at >= ? GROUP BY check_name HAVING COUNT(DISTINCT player_uuid) >= ? ORDER BY check_name",
                row -> new Burst(row.getString("check_name"), row.getInt("players"), List.of(row.getString("servers").split(","))),
                Timestamp.from(since), players);
    }

    public List<Entry> latest(Optional<UUID> player, int days, int limit) {
        var rows = db.queryList("SELECT * FROM bc_anticheat_evidence WHERE recorded_at >= CURRENT_TIMESTAMP - INTERVAL ? DAY"
                        + (player.isPresent() ? " AND player_uuid = ?" : "") + " ORDER BY id DESC LIMIT ?",
                row -> {
                    int replayTick = row.getInt("replay_tick");
                    var replay = Optional.ofNullable(row.getString("replay_uuid"))
                            .map(id -> new AnticheatEvidence.Replay(UUID.fromString(id), replayTick));
                    return new Entry(row.getLong("id"), new AnticheatEvidence(UUID.fromString(row.getString("player_uuid")),
                            row.getString("player_name"), row.getString("server"), row.getTimestamp("recorded_at").toInstant(),
                            row.getString("check_name"), row.getString("description"), row.getString("violations"),
                            row.getString("verbose"), replay), false);
                }, player.isPresent() ? new Object[]{days, player.get().toString(), limit} : new Object[]{days, limit});
        if (rows.stream().noneMatch(entry -> entry.evidence().replay().isPresent())) {
            return rows;
        }
        boolean tablesExist = db.queryOne("SELECT COUNT(*) = 2 FROM information_schema.tables WHERE table_schema = DATABASE() "
                        + "AND table_name IN ('bc_replays', 'bc_replay_players')", row -> row.getBoolean(1)).orElse(false);
        if (!tablesExist) {
            return rows;
        }
        var replays = rows.stream().flatMap(entry -> entry.evidence().replay().stream())
                .map(replay -> replay.id().toString()).distinct().toList();
        var published = new HashMap<Participant, Integer>();
        db.queryList("SELECT r.replay_uuid, p.player_uuid, r.duration_ticks FROM bc_replays r JOIN bc_replay_players p "
                        + "ON p.replay_uuid = r.replay_uuid WHERE r.replay_uuid IN ("
                        + String.join(",", Collections.nCopies(replays.size(), "?")) + ")",
                row -> Map.entry(new Participant(UUID.fromString(row.getString("replay_uuid")), UUID.fromString(row.getString("player_uuid"))),
                        row.getInt("duration_ticks")), replays.toArray())
                .forEach(entry -> published.put(entry.getKey(), entry.getValue()));
        return rows.stream().map(entry -> {
            var evidence = entry.evidence();
            boolean available = evidence.replay().map(replay ->
                    published.getOrDefault(new Participant(replay.id(), evidence.player()), 0) > replay.tick()).orElse(false);
            return new Entry(entry.id(), evidence, available);
        }).toList();
    }
}
