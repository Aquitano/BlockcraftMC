package me.blockcraft.common.nick;

import me.blockcraft.common.db.Database;

import java.util.Optional;
import java.util.UUID;

/** The nick a player currently wears, network-wide, so every server re-applies it on join. */
public final class NickRepository {

    private final Database db;

    public NickRepository(Database db) {
        this.db = db;
    }

    public Optional<Nick> get(UUID player) {
        return db.queryOne("SELECT nick, skin_owner, rank_group FROM bc_nicks WHERE player_uuid = ?",
                row -> new Nick(row.getString("nick"), row.getString("skin_owner"), row.getString("rank_group")), player.toString());
    }

    /**
     * Stores {@code nick} as the one the player wears, unless another account wears it already or a known account is
     * called that, so a name typed into a command never means two players. A refused nick leaves the player's
     * previous one in place; answers whether it was stored.
     */
    public boolean claim(UUID player, Nick nick) {
        try {
            return db.transaction(sql -> {
                if (sql.queryOne("SELECT 1 FROM bc_players WHERE lower(name) = lower(?) AND uuid <> ?", row -> true,
                        nick.name(), player.toString()).isPresent()) {
                    return false;
                }
                sql.update("DELETE FROM bc_nicks WHERE player_uuid = ?", player.toString());
                if (sql.update("INSERT INTO bc_nicks (player_uuid, nick, skin_owner, rank_group) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
                        player.toString(), nick.name(), nick.skinOwner(), nick.rankGroup()) == 0) {
                    throw new WornByAnother();
                }
                return true;
            });
        } catch (WornByAnother taken) {
            return false;
        }
    }

    /** Rolls the claim back, so the player keeps the nick they wore before. */
    private static final class WornByAnother extends RuntimeException {
        WornByAnother() {
            super(null, null, false, false);
        }
    }

    /** Answers whether the player was wearing a nick at all. */
    public boolean clear(UUID player) {
        return db.update("DELETE FROM bc_nicks WHERE player_uuid = ?", player.toString()) > 0;
    }
}
