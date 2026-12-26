package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.Blow;

import java.util.Map;
import java.util.Optional;

/**
 * What a boss takes before it collapses. Every blow wears it down by its kind, a hit on the core more; through the end
 * of a wind-up and the attack itself, its hyperarmour, only a fraction of that counts. Left alone for a while it comes
 * back. Worn to nothing it collapses as soon as it is not attacking, and the first knife into its core then is a
 * riposte. It rises with part of its stance and cannot collapse again for a while.
 */
public final class Stance {

    /**
     * {@code points} for one fighter and {@code perFighter} more for each other; {@code regen} points a second come back
     * once {@code regenDelayTicks} passed without a blow. Through the last {@code hyperarmour} share of a wind-up and the
     * active part a blow counts {@code hyperarmourFactor}. A collapse lasts {@code breakTicks} and plays {@code clip};
     * the boss rises with {@code refill} of its points and cannot collapse for {@code immuneTicks}, and a riposte deals
     * {@code riposte} of its health. {@code blows} is what each kind wears off, and a hit on the core {@code core} more.
     */
    public record Rules(double points, double perFighter, double regen, int regenDelayTicks, double hyperarmour,
                        double hyperarmourFactor, int breakTicks, double refill, int immuneTicks, double riposte,
                        Optional<String> clip, Map<Blow.Kind, Double> blows, double core) {

        public Rules {
            blows = Map.copyOf(blows);
        }
    }

    private final Rules rules;
    private final double full;
    private double points;
    private int calmSince;
    private int immuneUntil;
    private int collapsedUntil = Integer.MIN_VALUE;
    private boolean riposted;

    public Stance(Rules rules, int fighters, int tick) {
        this.rules = rules;
        this.full = rules.points() + rules.perFighter() * Math.max(0, fighters - 1);
        this.points = full;
        this.calmSince = tick;
    }

    public double points() {
        return points;
    }

    public double full() {
        return full;
    }

    /** Wears it down by {@code count} blows of {@code kind}; a collapsed boss takes nothing more. Whether this blow wore it out. */
    public boolean take(Blow.Kind kind, int count, boolean core, boolean hyperarmour, int tick) {
        double amount = rules.blows().getOrDefault(kind, 0.0) * count + (core ? rules.core() : 0);
        if (collapsed(tick) || amount <= 0) {
            return false;
        }
        boolean standing = points > 0;
        points = Math.max(0, points - amount * (hyperarmour ? rules.hyperarmourFactor() : 1));
        calmSince = tick;
        return standing && points <= 0;
    }

    public void tick(int tick) {
        if (!collapsed(tick) && tick - calmSince >= rules.regenDelayTicks() && points < full) {
            points = Math.min(full, points + rules.regen() / 20);
        }
    }

    /** Whether it is worn to nothing and may collapse now. */
    public boolean spent(int tick) {
        return points <= 0 && tick >= immuneUntil && !collapsed(tick);
    }

    public void collapse(int tick) {
        collapsedUntil = tick + rules.breakTicks();
        riposted = false;
    }

    public boolean collapsed(int tick) {
        return tick < collapsedUntil;
    }

    public void rise(int tick) {
        points = full * rules.refill();
        immuneUntil = tick + rules.immuneTicks();
        calmSince = tick;
    }

    /** Whether a blow is the riposte: the first knife into the core while it lies collapsed. */
    public boolean ripostes(Blow.Kind kind, boolean core, int tick) {
        if (kind != Blow.Kind.KNIFE || !core || !collapsed(tick) || riposted) {
            return false;
        }
        riposted = true;
        return true;
    }

    /** Sets it to {@code share} of its points, as /zdebug does. */
    public void set(double share, int tick) {
        points = full * Math.clamp(share, 0, 1);
        calmSince = tick;
    }
}
