package me.blockcraft.system.friends;

import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.Sql;
import me.blockcraft.common.player.PlayerPair;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * {@code bc_friends}: one row per pair, the two uuids ordered so that the pair can only exist once, the player who
 * asked in {@code requester}. A request is a {@code PENDING} row that turns into {@code ACCEPTED} or is deleted;
 * the name shown next to a friend comes from {@code bc_players}, so a rename follows by itself.
 */
public final class FriendRepository {

    private static final String PENDING = "PENDING";
    private static final String ACCEPTED = "ACCEPTED";

    private final Database db;

    public FriendRepository(Database db) {
        this.db = db;
    }

    public List<Friend> friendsOf(UUID player) {
        return db.queryList("SELECT p.uuid, p.name, f.created_at FROM bc_friends f "
                        + "JOIN bc_players p ON p.uuid = CASE WHEN f.first_player = ? THEN f.second_player ELSE f.first_player END "
                        + "WHERE f.status = '" + ACCEPTED + "' AND (f.first_player = ? OR f.second_player = ?) ORDER BY p.name",
                FriendRepository::map, player, player, player);
    }

    /** The friends of each of the players in one query; a player without friends is left out. */
    public Map<UUID, List<Friend>> friendsOf(Collection<UUID> players) {
        return db.queryList("SELECT f.first_player AS player, p.uuid, p.name, f.created_at FROM bc_friends f "
                        + "JOIN bc_players p ON p.uuid = f.second_player WHERE f.status = '" + ACCEPTED + "' AND f.first_player = ANY(?) "
                        + "UNION ALL SELECT f.second_player, p.uuid, p.name, f.created_at FROM bc_friends f "
                        + "JOIN bc_players p ON p.uuid = f.first_player WHERE f.status = '" + ACCEPTED + "' AND f.second_player = ANY(?)",
                row -> Map.entry(row.getObject("player", UUID.class), map(row)),
                new Sql.UuidArray(players), new Sql.UuidArray(players)).stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    public List<UUID> friendUuidsOf(UUID player) {
        return db.queryList("SELECT CASE WHEN first_player = ? THEN second_player ELSE first_player END AS other FROM bc_friends "
                        + "WHERE status = '" + ACCEPTED + "' AND (first_player = ? OR second_player = ?)",
                row -> row.getObject("other", UUID.class), player, player, player);
    }

    /** The open requests waiting for {@code player} to answer, expired ones left out. */
    public List<Friend> requestsTo(UUID player, int validMinutes) {
        return db.queryList("SELECT p.uuid, p.name, f.created_at FROM bc_friends f JOIN bc_players p ON p.uuid = f.requester "
                        + "WHERE f.status = '" + PENDING + "' AND f.requester <> ? "
                        + "AND (f.first_player = ? OR f.second_player = ?) "
                        + "AND f.created_at > NOW() - make_interval(mins => ?) ORDER BY f.created_at",
                FriendRepository::map, player, player, player, validMinutes);
    }

    public int countFriends(UUID player) {
        return db.queryOne("SELECT COUNT(*) FROM bc_friends WHERE status = '" + ACCEPTED + "' "
                        + "AND (first_player = ? OR second_player = ?)",
                row -> row.getInt(1), player, player).orElse(0);
    }

    public boolean areFriends(UUID player, UUID other) {
        var pair = PlayerPair.of(player, other);
        return db.queryOne("SELECT 1 FROM bc_friends WHERE status = '" + ACCEPTED + "' "
                        + "AND first_player = ? AND second_player = ?",
                row -> true, pair.first(), pair.second()).isPresent();
    }

    /** Whether either side already has an open request to the other. */
    public boolean hasOpenRequest(UUID player, UUID other, int validMinutes) {
        var pair = PlayerPair.of(player, other);
        return db.queryOne("SELECT 1 FROM bc_friends WHERE status = '" + PENDING + "' "
                        + "AND first_player = ? AND second_player = ? "
                        + "AND created_at > NOW() - make_interval(mins => ?)",
                row -> true, pair.first(), pair.second(), validMinutes).isPresent();
    }

    /** Replaces whatever stale row the pair had, so an expired request can be sent again. */
    public void request(UUID requester, UUID target) {
        var pair = PlayerPair.of(requester, target);
        db.update("INSERT INTO bc_friends (first_player, second_player, requester, status) VALUES (?, ?, ?, '" + PENDING + "') "
                        + "ON CONFLICT (first_player, second_player) DO UPDATE SET requester = EXCLUDED.requester, status = EXCLUDED.status, created_at = NOW()",
                pair.first(), pair.second(), requester);
    }

    /** False when there was no open request from {@code requester}. */
    public boolean accept(UUID requester, UUID target, int validMinutes) {
        var pair = PlayerPair.of(requester, target);
        return db.update("UPDATE bc_friends SET status = '" + ACCEPTED + "', created_at = NOW() "
                        + "WHERE first_player = ? AND second_player = ? AND requester = ? AND status = '" + PENDING + "' "
                        + "AND created_at > NOW() - make_interval(mins => ?)",
                pair.first(), pair.second(), requester, validMinutes) > 0;
    }

    public boolean deleteRequest(UUID requester, UUID target) {
        var pair = PlayerPair.of(requester, target);
        return db.update("DELETE FROM bc_friends WHERE first_player = ? AND second_player = ? AND requester = ? "
                        + "AND status = '" + PENDING + "'",
                pair.first(), pair.second(), requester) > 0;
    }

    public boolean remove(UUID player, UUID other) {
        var pair = PlayerPair.of(player, other);
        return db.update("DELETE FROM bc_friends WHERE status = '" + ACCEPTED + "' "
                        + "AND first_player = ? AND second_player = ?",
                pair.first(), pair.second()) > 0;
    }

    public void deleteExpiredRequests(int validMinutes) {
        db.update("DELETE FROM bc_friends WHERE status = '" + PENDING + "' AND created_at <= NOW() - make_interval(mins => ?)",
                validMinutes);
    }

    private static Friend map(ResultSet row) throws SQLException {
        return new Friend(row.getObject("uuid", UUID.class), row.getString("name"), row.getTimestamp("created_at").toInstant());
    }
}
