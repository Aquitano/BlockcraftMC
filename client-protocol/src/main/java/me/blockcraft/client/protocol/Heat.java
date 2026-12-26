package me.blockcraft.client.protocol;

import java.util.Optional;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * A blaster's heat instead of ammunition: every shot heats it, a pause cools it, and a gun that reaches full heat
 * vents for {@link Rules#ventTicks} before it fires again, cooling from full to nothing meanwhile. A fresh pull of the
 * trigger while the cooling heat is inside the vent's window ends the vent at once; one outside it lengthens the vent.
 */
public final class Heat {

    public enum Trigger { FIRED, OVERHEATED, TOO_SOON, VENTING }

    public enum VentCatch { CAUGHT, MISSED, NOT_COUNTED }

    /** {@code windowShare} of the meter is the vent's window and a miss adds {@code missPenaltyShare} of the vent. */
    public record Rules(int coolDelayTicks, double coolPerTick, int ventTicks, double windowShare, double missPenaltyShare) {
    }

    /**
     * The meter cells, as 0-based indices, from {@code low} up to, not including, {@code high}; a pull catches the window
     * while the last lit cell is one of them.
     */
    public record Window(int low, int high) {
    }

    /** The meter shows heat in these cells, and a window covers whole cells so the HUD draws exactly what a pull must hit. */
    public static final int METER_CELLS = 10;
    /** A pull this long after the last pull or shot is fresh, so clicking straight on through a vent catches nothing. */
    private static final int RELEASED_AFTER_TICKS = 8;
    private static final double FULL = 100;
    private static final long LONG_AGO = Long.MIN_VALUE / 2;

    private final Rules rules;
    private final RandomGenerator random;
    private double heat;
    private long lastShot = LONG_AGO;
    private long lastPull = LONG_AGO;
    private long ventedUntil = LONG_AGO;
    private int ventLength = 1;
    private Optional<Window> window = Optional.empty();

    public Heat(Rules rules) {
        this(rules, new Random());
    }

    public Heat(Rules rules, RandomGenerator random) {
        this.rules = rules;
        this.random = random;
    }

    /** Whether a shot leaves the gun at {@code tick}; an overheating shot still does. */
    public Trigger fire(long tick, int minTicksBetween, double heatPerShot) {
        return fire(tick, minTicksBetween, heatPerShot, 0);
    }

    /**
     * As {@link #fire(long, int, double)} for a shot timed on another clock, which may arrive up to {@code graceTicks}
     * early. The next shot still waits a whole interval after this one was due, so the grace never quickens the gun.
     */
    public Trigger fire(long tick, int minTicksBetween, double heatPerShot, int graceTicks) {
        if (venting(tick + graceTicks)) {
            return Trigger.VENTING;
        }
        if (tick + graceTicks < lastShot + minTicksBetween) {
            return Trigger.TOO_SOON;
        }
        lastShot = Math.max(tick, lastShot + minTicksBetween);
        if (venting(tick)) {
            ventedUntil = tick;
            window = Optional.empty();
        }
        heat = Math.min(FULL, heat + heatPerShot);
        if (heat < FULL) {
            return Trigger.FIRED;
        }
        ventLength = Math.max(1, rules.ventTicks());
        ventedUntil = tick + ventLength;
        int cells = Math.clamp(Math.round(rules.windowShare() * METER_CELLS), 0, METER_CELLS / 2);
        int low = cells == 0 ? 0 : random.nextInt(METER_CELLS / 2 - cells + 1);
        window = cells == 0 ? Optional.empty() : Optional.of(new Window(low, low + cells));
        return Trigger.OVERHEATED;
    }

    /**
     * A pull of the trigger during a vent. Only the first fresh pull counts: one that keeps on from the overheating shot
     * does not, and after one try the window is gone.
     */
    public VentCatch pull(long tick) {
        return pull(tick, tick);
    }

    /**
     * As {@link #pull(long)}, but the window is judged on the meter as it stood at {@code seen}, where the player saw it
     * before the pull reached this side. A vent that has ended by {@code tick} stays ended.
     */
    public VentCatch pull(long tick, long seen) {
        boolean fresh = tick - Math.max(lastPull, lastShot) >= RELEASED_AFTER_TICKS;
        lastPull = tick;
        if (!venting(tick) || !fresh || window.isEmpty()) {
            return VentCatch.NOT_COUNTED;
        }
        var tried = window.get();
        window = Optional.empty();
        int lit = litCells(Math.min(seen, tick));
        if (lit > tried.low() && lit <= tried.high()) {
            ventedUntil = tick;
            heat = 0;
            return VentCatch.CAUGHT;
        }
        int penalty = (int) Math.round(rules.missPenaltyShare() * rules.ventTicks());
        ventedUntil += penalty;
        ventLength += penalty;
        tick(tick);
        return VentCatch.MISSED;
    }

    /** During a vent the heat follows the vent's progress; otherwise a gun cools once it has paused long enough. */
    public void tick(long tick) {
        if (venting(tick)) {
            heat = FULL * (ventedUntil - tick) / ventLength;
        } else if (tick - lastShot >= rules.coolDelayTicks()) {
            heat = Math.max(0, heat - rules.coolPerTick());
        }
    }

    /** The first tick a gun that waits {@code minTicksBetween} between shots fires again, venting aside. */
    public long readyAt(int minTicksBetween) {
        return lastShot + minTicksBetween;
    }

    public long lastShot() {
        return lastShot;
    }

    /** The gun fired at {@code tick} without this side firing it, as a vehicle's gun sharing its heat does. */
    public void firedElsewhere(long tick) {
        lastShot = Math.max(lastShot, tick);
    }

    public boolean venting(long tick) {
        return tick < ventedUntil;
    }

    public int ventTicks(long tick) {
        return (int) Math.max(0, ventedUntil - tick);
    }

    /** The window a pull can still hit during this vent. */
    public Optional<Window> window(long tick) {
        return venting(tick) ? window : Optional.empty();
    }

    /** How many meter cells a vent shows lit: every cell the cooling heat has not yet left. */
    public int litCells(long tick) {
        return (int) Math.ceil((double) ventTicks(tick) * METER_CELLS / ventLength);
    }

    /**
     * Takes over {@code level} of full heat, a vent with {@code ventTicks} left and its {@code window} from the gun's
     * authority, keeping when this gun last fired.
     */
    public void correct(long tick, double level, int ventTicks, Optional<Window> window) {
        heat = Math.clamp(level, 0, 1) * FULL;
        if (ventTicks > 0) {
            ventLength = Math.max(ventTicks, Math.max(1, rules.ventTicks()));
            ventedUntil = tick + ventTicks;
            this.window = window;
        } else if (venting(tick)) {
            ventedUntil = tick;
            this.window = Optional.empty();
        }
    }

    public boolean warning(double threshold, double nextShotHeat) {
        return heat / FULL >= threshold || heat + nextShotHeat >= FULL;
    }

    /** 0 to 1, as the experience bar shows it. */
    public float level() {
        return (float) (heat / FULL);
    }
}
