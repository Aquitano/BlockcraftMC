package me.blockcraft.zombies.game.boss;

import java.util.ArrayDeque;
import java.util.Deque;

/** How much punishment a boss takes before it reels: hits within a window add up, and enough of them break its posture. */
public final class Posture {

    /** Losing {@code share} of its full health within {@code windowTicks} staggers the boss for {@code staggerTicks}. */
    public record Rules(double share, int windowTicks, int staggerTicks) { }

    private record Hit(int tick, double share) { }

    private final Rules rules;
    private final Deque<Hit> hits = new ArrayDeque<>();
    private double total;

    public Posture(Rules rules) {
        this.rules = rules;
    }

    /** Takes a hit of {@code share} of the boss's full health; whether that broke its posture, which then starts afresh. */
    public boolean take(int tick, double share) {
        while (!hits.isEmpty() && tick - hits.peekFirst().tick() >= rules.windowTicks()) {
            total -= hits.removeFirst().share();
        }
        hits.addLast(new Hit(tick, share));
        total += share;
        if (total < rules.share()) {
            return false;
        }
        reset();
        return true;
    }

    public void reset() {
        hits.clear();
        total = 0;
    }
}
