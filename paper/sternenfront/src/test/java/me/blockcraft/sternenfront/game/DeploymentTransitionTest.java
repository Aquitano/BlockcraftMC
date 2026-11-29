package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DeploymentTransitionTest {
    @Test
    public void aScreenAlreadyBlackChangesAtOnceAndFadesInAfterTwoDarkFrames() {
        var frames = new ArrayList<Double>();
        var changes = new AtomicInteger();
        var transition = DeploymentTransition.fromBlack(6, changes::incrementAndGet, frames::add);
        transition.tick();
        assertEquals(1, changes.get());
        for (int tick = 0; tick < 10; tick++) transition.tick();
        assertEquals(1, changes.get());
        assertEquals(List.of(1.0, 1.0, 1.0), frames.subList(0, 3));
        assertEquals(0.0, frames.getLast(), 0);
    }

    @Test
    public void teleportOccursOnceAfterTwoFullyDarkFramesAndThenFadesBackIn() {
        var frames = new ArrayList<Double>();
        var teleports = new AtomicInteger();
        var transition = new DeploymentTransition(6, () -> {
            assertEquals(1.0, frames.get(6), 0);
            assertEquals(1.0, frames.get(7), 0);
            assertEquals(1.0, frames.getLast(), 0);
            teleports.incrementAndGet();
        }, frames::add);
        for (int tick = 0; tick < 20; tick++) transition.tick();
        assertEquals(1, teleports.get());
        assertEquals(1.0, frames.get(10), 0);
        assertEquals(0.0, frames.getFirst(), 0);
        assertEquals(0.0, frames.getLast(), 0);
        assertTrue(transition.tick());
    }

    @Test
    public void aTransitionTakingOverMidFadeStartsAtThatDarknessAndNeverBrightens() {
        var frames = new ArrayList<Double>();
        var transition = DeploymentTransition.from(0.5, 6, () -> { }, frames::add);
        for (int tick = 0; tick < 4; tick++) transition.tick();
        assertEquals(List.of(0.5, 4.0 / 6, 5.0 / 6, 1.0), frames);
    }

    @Test
    public void cancellingTheTransitionPreventsAQueuedTeleport() {
        var teleports = new AtomicInteger();
        var transition = new DeploymentTransition(6, teleports::incrementAndGet, ignored -> {});
        for (int tick = 0; tick < 7; tick++) transition.tick();
        transition.close();
        for (int tick = 0; tick < 20; tick++) assertTrue(transition.tick());
        assertEquals(0, teleports.get());
    }
}
