package me.blockcraft.sternenfront.game;

import me.blockcraft.client.protocol.Handling;
import me.blockcraft.client.protocol.Heat;
import me.blockcraft.client.protocol.Spread;
import me.blockcraft.client.protocol.ToClient;
import me.blockcraft.client.protocol.ToServer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The shots a player's client mod says it fired, each checked against the server's rules before it fires. The client
 * times its shots on its own clock, so a shot may arrive up to {@link Rules#graceTicks} early without being refused,
 * and the gun still waits whole intervals between them. Shots are numbered; one out of turn is refused and leaves the
 * count where it was, and every other shot, fired or not, moves it on.
 *
 * <p>A burst's follow-up bolts belong to the pull that started it: each is due a whole spacing after the one before, on
 * the spacing the gun had at the pull, and counts as fired then. One that arrives later than its due tick and the grace
 * is never refused for it; it is judged as fired at that tick, at most {@link Rules#followUpRewindTicks} back, since the
 * packet carries no send time and a client stalled for a frame sends its bolts as late as one that held them back.
 */
public final class ClientShots {

    /**
     * How early a shot may come, how far its look may stray from the last look the server heard of, and how many ticks
     * at most a vent pull is judged before it arrived, and how far back at most a late follow-up bolt is judged.
     */
    public record Rules(int graceTicks, double offViewDegrees, int ventRewindTicks, int followUpRewindTicks) {

        private static final double MS_PER_TICK = 50;

        /** Where the player saw the vent meter when their pull arrives at {@code tick}: a round trip earlier. */
        public long ventSeenAt(long tick, int pingMs) {
            return tick - Math.min((long) Math.ceil(pingMs / MS_PER_TICK), ventRewindTicks);
        }
    }

    /** What the server knows of the shooter as a shot arrives. */
    public record Shooter(long tick, boolean onField, boolean riding, float yaw, float pitch, boolean sprinting,
                          long sprintedAt) {
    }

    /** The blaster the shooter holds, as it fires now. */
    public record Gun(Blaster.Stats stats, Handling.Factors handling, Heat heat) {
    }

    public enum Verdict {
        FIRED, OVERHEATED, FOLLOWED, OUT_OF_TURN, OFF_FIELD, UNARMED, RIDING, BAD_LOOK, OFF_VIEW, LOWERED, TOO_SOON,
        VENTING, NO_BURST;

        public boolean fires() {
            return this == FIRED || this == OVERHEATED || this == FOLLOWED;
        }
    }

    /** A shot's verdict and how many ticks before it arrived its bolt counts as fired. */
    public record Judged(Verdict verdict, int ticksLate) {

        static Judged now(Verdict verdict) {
            return new Judged(verdict, 0);
        }
    }

    private static final int MAX_REJECTED = 64;

    private int expected;
    private int acknowledged = -1;
    private long burstFrom;
    private int burstTicks;
    private int followUps;
    private int followUpsLeft;
    private final List<Integer> rejected = new ArrayList<>();
    private boolean reportDue;
    private boolean firedElsewhere;
    private int fired;
    private final Map<Verdict, Integer> refused = new EnumMap<>(Verdict.class);

    /** How many shots fired since the last tally, and how many were refused for each reason. */
    public record Tally(int fired, Map<Verdict, Integer> refused) {

        public boolean empty() {
            return fired == 0 && refused.isEmpty();
        }
    }

    /** {@code gun} is empty when the shooter holds no blaster of theirs. */
    public Judged check(ToServer.Shot shot, Shooter shooter, Optional<Gun> gun, Rules rules) {
        reportDue = true;
        if (shot.sequence() != expected) {
            reject(shot.sequence());
            refused.merge(Verdict.OUT_OF_TURN, 1, Integer::sum);
            return Judged.now(Verdict.OUT_OF_TURN);
        }
        expected++;
        acknowledged = shot.sequence();
        var judged = judge(shot, shooter, gun, rules);
        if (judged.verdict().fires()) {
            fired++;
        } else {
            reject(shot.sequence());
            refused.merge(judged.verdict(), 1, Integer::sum);
        }
        return judged;
    }

    private Judged judge(ToServer.Shot shot, Shooter shooter, Optional<Gun> held, Rules rules) {
        long tick = shooter.tick();
        if (!shooter.onField()) {
            return Judged.now(Verdict.OFF_FIELD);
        }
        if (held.isEmpty()) {
            return Judged.now(Verdict.UNARMED);
        }
        var stats = held.get().stats();
        if (shooter.riding()) {
            return Judged.now(Verdict.RIDING);
        }
        if (!Float.isFinite(shot.yaw()) || !Float.isFinite(shot.pitch()) || Math.abs(shot.pitch()) > 90) {
            return Judged.now(Verdict.BAD_LOOK);
        }
        if (degreesBetween(shot.yaw(), shot.pitch(), shooter.yaw(), shooter.pitch()) > rules.offViewDegrees()) {
            return Judged.now(Verdict.OFF_VIEW);
        }
        if (shooter.sprinting() || held.get().handling().lowered(shooter.sprintedAt(), tick + rules.graceTicks())) {
            return Judged.now(Verdict.LOWERED);
        }
        if (shot.followUp()) {
            long due = burstFrom + (long) (followUps + 1) * burstTicks;
            if (followUpsLeft <= 0) {
                return Judged.now(Verdict.NO_BURST);
            }
            if (tick + rules.graceTicks() < due) {
                return Judged.now(Verdict.TOO_SOON);
            }
            followUps++;
            followUpsLeft--;
            long late = tick - (due + rules.graceTicks());
            return new Judged(Verdict.FOLLOWED, (int) Math.clamp(late, 0, rules.followUpRewindTicks()));
        }
        var verdict = switch (held.get().heat().fire(tick, stats.cooldownTicks(), stats.heat(), rules.graceTicks())) {
            case TOO_SOON -> Verdict.TOO_SOON;
            case VENTING -> Verdict.VENTING;
            case FIRED -> Verdict.FIRED;
            case OVERHEATED -> Verdict.OVERHEATED;
        };
        if (verdict.fires()) {
            burstFrom = tick;
            burstTicks = stats.burstTicks();
            followUps = 0;
            followUpsLeft = stats.bolts() - 1;
        }
        return Judged.now(verdict);
    }

    private void reject(int sequence) {
        if (rejected.size() < MAX_REJECTED) {
            rejected.add(sequence);
        }
    }

    /** What happened to the shots since the last tally, once. */
    public Tally tally() {
        var tally = new Tally(fired, Map.copyOf(refused));
        fired = 0;
        refused.clear();
        return tally;
    }

    /** A new life ends the last one's burst, though its shots keep counting. */
    public void deployed() {
        followUpsLeft = 0;
    }

    /** The number the client's next shot carries. */
    public int expected() {
        return expected;
    }

    /** The gun changed outside a shot, as a caught vent does, so the client hears of it with the next report. */
    public void changed() {
        reportDue = true;
    }

    /** The gun fired a shot the client did not send, as a vehicle's gun does, so the next report says when. */
    public void firedElsewhere() {
        reportDue = true;
        firedElsewhere = true;
    }

    /** What the client has not heard yet, once. */
    public Optional<ToClient.WeaponState> report(Heat heat, long tick) {
        if (!reportDue) {
            return Optional.empty();
        }
        reportDue = false;
        var state = new ToClient.WeaponState(heat.level(), heat.ventTicks(tick), heat.window(tick), acknowledged, rejected,
                firedElsewhere ? OptionalInt.of((int) (tick - heat.lastShot())) : OptionalInt.empty());
        rejected.clear();
        firedElsewhere = false;
        return Optional.of(state);
    }

    private static double degreesBetween(float yaw, float pitch, float otherYaw, float otherPitch) {
        var one = Spread.Direction.look(yaw, pitch);
        var other = Spread.Direction.look(otherYaw, otherPitch);
        double cosine = one.x() * other.x() + one.y() * other.y() + one.z() * other.z();
        return Math.toDegrees(Math.acos(Math.clamp(cosine, -1, 1)));
    }
}
