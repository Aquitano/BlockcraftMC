package me.blockcraft.sternenfront.game;

import java.util.function.DoubleConsumer;

/**
 * Fades the screen to black, makes the change two dark frames later and fades back in two more after it, which gives
 * the client the new place and what it rides before any of it shows.
 */
final class DeploymentTransition implements AutoCloseable {
    private static final int DARK_TICKS = 2;

    private final int fadeTicks;
    private final Runnable teleport;
    private final DoubleConsumer frame;
    private int tick;
    private boolean finished;

    DeploymentTransition(int fadeTicks, Runnable teleport, DoubleConsumer frame) {
        this.fadeTicks = fadeTicks;
        this.teleport = teleport;
        this.frame = frame;
    }

    /** Starts on the black frame with the change, for a screen that is black already. */
    static DeploymentTransition fromBlack(int fadeTicks, Runnable teleport, DoubleConsumer frame) {
        var transition = new DeploymentTransition(fadeTicks, teleport, frame);
        transition.tick = fadeTicks + DARK_TICKS;
        return transition;
    }

    /**
     * Starts the fade to black at {@code darkness}, where a fade this one takes over left the screen: from 0 it would
     * show the clear screen for a frame first.
     */
    static DeploymentTransition from(double darkness, int fadeTicks, Runnable teleport, DoubleConsumer frame) {
        var transition = new DeploymentTransition(fadeTicks, teleport, frame);
        transition.tick = (int) Math.round(Math.clamp(darkness, 0, 1) * fadeTicks);
        return transition;
    }

    boolean tick() {
        if (finished) return true;
        int teleportTick = fadeTicks + DARK_TICKS;
        int fadeInTick = teleportTick + DARK_TICKS;
        double opacity = tick <= fadeTicks ? (double) tick / fadeTicks
                : 1.0 - (double) Math.max(0, tick - fadeInTick) / fadeTicks;
        frame.accept(Math.clamp(opacity, 0, 1));
        if (tick == teleportTick) teleport.run();
        finished |= tick++ >= fadeInTick + fadeTicks;
        return finished;
    }

    @Override
    public void close() {
        finished = true;
    }
}
