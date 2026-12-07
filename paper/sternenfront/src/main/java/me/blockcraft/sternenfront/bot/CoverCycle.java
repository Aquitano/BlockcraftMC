package me.blockcraft.sternenfront.bot;

/**
 * A bot at its cover: behind it for a while, then out at a spot with a line to the enemy for a while, and back. Each
 * stretch counts from the bot's arrival, so the walk between the two spots costs it no time behind cover or out of it.
 */
final class CoverCycle {

    enum Turn { STAY, PEEK, DUCK }

    private boolean peeking;
    private boolean ducking;
    private long until;

    boolean peeking() {
        return peeking;
    }

    /** Whether the stretch the bot is in has run out, so its next turn is due without waiting for its route check. */
    boolean due(long tick) {
        return until > 0 && tick >= until;
    }

    /** Whether the bot has yet to arrive where this stretch wants it. */
    boolean underway() {
        return until == 0;
    }

    /** Whether the bot is on its step back from its peek, which ends as it arrives behind its cover. */
    boolean ducking() {
        return ducking;
    }

    void reset() {
        peeking = false;
        ducking = false;
        until = 0;
    }

    /**
     * {@code arrived} says whether the bot stands where this stretch wants it, and {@code ticks} how long the stretch
     * lasts. {@link Turn#PEEK} asks for a spot to peek from, which {@link #peek} answers.
     */
    Turn update(boolean arrived, long tick, int ticks) {
        if (!arrived) {
            return Turn.STAY;
        }
        if (until == 0) {
            until = tick + Math.max(1, ticks);
            ducking = false;
            return Turn.STAY;
        }
        if (tick < until) {
            return Turn.STAY;
        }
        until = 0;
        if (peeking) {
            peeking = false;
            ducking = true;
            return Turn.DUCK;
        }
        return Turn.PEEK;
    }

    void peek(boolean found) {
        peeking = found;
    }
}
