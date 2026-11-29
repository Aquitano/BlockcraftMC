package me.blockcraft.zombies.game.boss;

import org.bukkit.entity.Player;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** One move as it runs, from the start of its wind-up to the end of its recovery. */
final class Swing {

    final Move move;
    final int start;
    final int strikeAt;
    /** The shortest wind-up the move could have rolled in this phase, by which its zone fills. */
    final int shortest;
    final Optional<Player> target;
    /** Aimed at a fixed spot, as a scripted move is, rather than after a target. */
    final boolean fixed;
    final Vector targetStart;
    final int clipAt;
    final double clipSpeed;
    final Set<UUID> struck = new HashSet<>();
    Vector targetStrike;
    Vector aim;
    float yaw;
    Vector origin = new Vector();
    Vector direction = new Vector();
    /** How far round a sweep's blade has come, in degrees off the facing it struck at. */
    double blade;
    int activeEnd;
    /** When its recovery ends, once it has begun; until then negative. */
    int endAt = -1;
    boolean startedOpen;
    BlockVector landingFor;
    Vector landing;
    List<Vector> drops = List.of();
    Player thrown;
    int thrownAt;
    boolean landed;

    Swing(Move move, int start, int windup, int shortest, Optional<Player> target, boolean fixed, Vector aim, float yaw, int clipAt,
          double clipSpeed) {
        this.move = move;
        this.start = start;
        this.strikeAt = start + windup;
        this.shortest = shortest;
        this.activeEnd = strikeAt + move.timing().activeTicks();
        this.target = target;
        this.fixed = fixed;
        this.targetStart = target.map(player -> player.getLocation().toVector()).orElseGet(aim::clone);
        this.targetStrike = targetStart;
        this.aim = aim;
        this.yaw = yaw;
        this.clipAt = clipAt;
        this.clipSpeed = clipSpeed;
    }

    boolean recovering() {
        return endAt >= 0;
    }

    /** Whether blows count for little against its stance: through the last {@code share} of the wind-up and the active part. */
    boolean armoured(int tick, double share) {
        return !recovering() && tick >= start + (1 - share) * (strikeAt - start);
    }
}
