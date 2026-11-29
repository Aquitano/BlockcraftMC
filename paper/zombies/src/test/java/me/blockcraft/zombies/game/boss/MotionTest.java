package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;
import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.*;

public class MotionTest {

    private static final UUID RUNNER = UUID.randomUUID();

    @Test
    public void aMoveAimsWhereARunnerWillBeAndAtAStandingFighterItself() {
        var motion = new Motion();
        for (int tick = 0; tick < 6; tick++) {
            motion.sample(RUNNER, 0.25 * tick, 64, 0, tick);
        }
        var feet = new Vector(1.25, 64, 0);
        assertEquals(new Vector(3.75, 64, 0), motion.lead(RUNNER, feet, 10));
        assertEquals(feet, motion.lead(RUNNER, feet, 0));
        assertEquals(feet, motion.lead(UUID.randomUUID(), feet, 10));
    }

    @Test
    public void aDartShowsInHowFarTheyMovedOverTheLastTicksButNotBeforeTheyWereSeen() {
        var motion = new Motion();
        for (int tick = 0; tick < 10; tick++) {
            motion.sample(RUNNER, 0.35 * tick, 64, 0, tick);
        }
        assertEquals(2.1, motion.moved(RUNNER, 6).getX(), 1e-9);
        assertEquals(0.35, motion.moved(RUNNER, 1).getX(), 1e-9);
        var fresh = UUID.randomUUID();
        motion.sample(fresh, 0, 64, 0, 0);
        motion.sample(fresh, 0.3, 64, 0, 1);
        assertEquals(0.3, motion.moved(fresh, 6).getX(), 1e-9);
        assertEquals(0, motion.moved(UUID.randomUUID(), 6).length(), 1e-9);
    }

    @Test
    public void aTeleportIsNoPaceAndAJumpShowsInTheHighestFeet() {
        var motion = new Motion();
        motion.sample(RUNNER, 0, 64, 0, 0);
        motion.sample(RUNNER, 8, 64, 0, 1);
        motion.sample(RUNNER, 8, 65.2, 0, 2);
        assertEquals(0, motion.velocity(RUNNER).getX(), 1e-9);
        motion.sample(RUNNER, 8, 64.4, 0, 3);
        assertEquals(65.2, motion.highest(RUNNER, 2, 64), 1e-9);
        assertEquals(64.4, motion.highest(RUNNER, 1, 64), 1e-9);
    }
}
