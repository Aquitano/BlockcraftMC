package me.blockcraft.zombies.game.boss;

import org.bukkit.util.Vector;
import org.junit.Test;

import static org.junit.Assert.*;

public class GeometryTest {

    private static final Vector BOSS = new Vector(0, 64, 0);
    private static final Vector SOUTH = new Vector(0, 0, 1);

    @Test
    public void aCircleReachesItsRadiusOnItsOwnFloorOnly() {
        assertTrue(Geometry.inCircle(BOSS, 3, new Vector(2.9, 64, 0)));
        assertFalse(Geometry.inCircle(BOSS, 3, new Vector(3.1, 64, 0)));
        assertFalse(Geometry.inCircle(BOSS, 3, new Vector(1, 67, 0)));
    }

    @Test
    public void aConeReachesWithinItsAngleAndRangeAndWhoeverStandsInTheBoss() {
        assertTrue(Geometry.inCone(BOSS, SOUTH, 40, 6, new Vector(3, 64, 5)));
        assertFalse(Geometry.inCone(BOSS, SOUTH, 40, 6, new Vector(5, 64, 3)));
        assertFalse(Geometry.inCone(BOSS, SOUTH, 40, 6, new Vector(0, 64, 6.5)));
        assertFalse(Geometry.inCone(BOSS, SOUTH, 40, 6, new Vector(0, 64, -2)));
        assertTrue(Geometry.inCone(BOSS, SOUTH, 40, 6, new Vector(0.2, 64, -0.2)));
    }

    @Test
    public void aLaneHoldsWhoeverStandsAlongItWithinItsWidth() {
        assertTrue(Geometry.inLane(BOSS, SOUTH, 10, 1, new Vector(0.9, 64, 8)));
        assertFalse(Geometry.inLane(BOSS, SOUTH, 10, 1, new Vector(1.2, 64, 8)));
        assertFalse(Geometry.inLane(BOSS, SOUTH, 10, 1, new Vector(0, 64, 11.5)));
        assertFalse(Geometry.inLane(BOSS, SOUTH, 10, 1, new Vector(0, 64, -1.5)));
    }

    @Test
    public void aShockwaveRunsAlongItsFloorAndAJumpCountsFromTheFightersOwnFloor() {
        assertTrue(Geometry.onRing(BOSS, 5, 0.6, new Vector(5.4, 64, 0)));
        assertTrue(Geometry.onRing(BOSS, 5, 0.6, new Vector(5, 65, 0)));
        assertFalse(Geometry.onRing(BOSS, 5, 0.6, new Vector(3, 64, 0)));
        assertFalse(Geometry.onRing(BOSS, 5, 0.6, new Vector(5, 76, 0)));
        assertFalse(Geometry.jumped(65, 65, Geometry.JUMPED));
        assertTrue(Geometry.jumped(65.5, 65, Geometry.JUMPED));
        assertTrue(Geometry.jumped(65.25, 64, 1.1));
        assertFalse(Geometry.jumped(65.25, 64.16, 1.1));
    }

    @Test
    public void aFloorWideShockwaveStrikesEveryDistanceItsRingWasDrawnAtTwoTicksLaterEvenAtARunnerComingAtIt() {
        double radius = 30;
        int ticks = 46;
        double band = Geometry.waveBand(radius, ticks);
        assertEquals(radius, Geometry.waveDrawn(radius, ticks, ticks - Geometry.WAVE_LAG), 1e-9);
        assertEquals(radius, Geometry.waveStruck(radius, ticks, ticks), 1e-9);
        for (int step = 1; step <= ticks; step++) {
            assertEquals(Geometry.waveDrawn(radius, ticks, step - Geometry.WAVE_LAG), Geometry.waveStruck(radius, ticks, step), 1e-9);
        }
        for (double sprint : new double[] {0, -0.28}) {
            for (double start = 1; start <= radius; start += 0.1) {
                boolean struck = false;
                for (int step = 1; step <= ticks && !struck; step++) {
                    double at = Math.max(0, start + sprint * step);
                    struck = Geometry.onRing(BOSS, Geometry.waveStruck(radius, ticks, step), band, new Vector(at, 64, 0));
                }
                assertTrue("a fighter " + start + " blocks out, moving " + sprint + " a tick", struck);
            }
        }
        assertEquals(9, Geometry.waveStruck(9, 2, 2), 1e-9);
        assertEquals(9, Geometry.waveStruck(9, 1, 1), 1e-9);
    }

    @Test
    public void aBossTurnsAfterItsTargetTheShortWayRoundNoFasterThanItsRate() {
        assertEquals(12, Geometry.turn(0, 90, 12), 1e-6);
        assertEquals(90, Geometry.turn(85, 90, 12), 1e-6);
        assertEquals(-178, Geometry.turn(170, -170, 12), 1e-6);
        assertEquals(-12, Geometry.turn(0, -100, 12), 1e-6);
        assertEquals(0, Geometry.turn(0, 90, 0), 1e-6);
    }

    @Test
    public void aSweepingBladeCrossesOnlyItsStretchEachTickFromTheBosssLeft() {
        var left = new Vector(3, 64, 0);
        var right = new Vector(-3, 64, 0);
        assertTrue(Geometry.inSector(BOSS, -90, -60, 6.5, left));
        assertFalse(Geometry.inSector(BOSS, -90, -60, 6.5, right));
        assertTrue(Geometry.inSector(BOSS, 60, 90, 6.5, right));
        assertTrue(Geometry.inSector(BOSS, -15, 15, 6.5, new Vector(0, 64, 4)));
        assertFalse(Geometry.inSector(BOSS, -15, 15, 6.5, new Vector(0, 64, 7)));
        assertTrue(Geometry.inSector(BOSS, 170, 190, 6.5, new Vector(0, 64, -4)));
    }

    @Test
    public void aTurningBladeSweepsOnFromWhereItWasAndNeverPastTheConeItShowed() {
        double blade = -55;
        double turned = 0;
        for (int step = 1; step <= 6; step++) {
            turned += 8;
            double next = Geometry.blade(blade, turned, 55, step, 6);
            assertTrue(next >= blade && next <= 55);
            blade = next;
        }
        assertEquals(55, blade, 1e-9);
        assertEquals(-30.67, Geometry.blade(-55, 6, 55, 1, 6), 0.01);
        assertEquals(55, Geometry.blade(42, 30, 55, 5, 6), 1e-9);
        assertEquals(-20, Geometry.blade(-20, -40, 55, 2, 6), 1e-9);
    }

    @Test
    public void aFlareReachesAGalleryAboveWithinItsRingButSparesThoseCloseBy() {
        assertTrue(Geometry.inFlare(BOSS, 4, 12, new Vector(11, 76, 4)));
        assertFalse(Geometry.inFlare(BOSS, 4, 12, new Vector(12.5, 76, 0)));
        assertFalse(Geometry.inFlare(BOSS, 4, 12, new Vector(3, 76, 0)));
    }

    @Test
    public void onlyAMoveAcrossItsFacingGoesSideways() {
        assertEquals(2, Geometry.sideways(new Vector(2, 0, 0), SOUTH), 1e-9);
        assertEquals(2, Geometry.sideways(new Vector(-2, 0, 5), SOUTH), 1e-9);
        assertEquals(0, Geometry.sideways(new Vector(0, 1, 4), SOUTH), 1e-9);
        assertEquals(Math.sqrt(2), Geometry.sideways(new Vector(2, 0, 0), new Vector(1, 0, 1)), 1e-9);
    }

    @Test
    public void onlyAShooterWellOffItsFacingStandsBehindIt() {
        assertTrue(Geometry.behind(SOUTH, new Vector(0, 0, -5), 110));
        assertTrue(Geometry.behind(SOUTH, new Vector(-4, 0, -2), 110));
        assertFalse(Geometry.behind(SOUTH, new Vector(5, 0, 0), 110));
        assertFalse(Geometry.behind(SOUTH, new Vector(0, 2, 5), 110));
    }

    @Test
    public void aShotPopsAnOrbOnlyWhereItsLineMeetsTheOrbWithinReach() {
        var eye = new Vector(0, 65.6, 0);
        var orb = new Vector(0.3, 65.6, 10);
        assertEquals(9.6, Geometry.rayToBall(eye, SOUTH, 20, orb, 0.5).orElseThrow(), 0.01);
        assertTrue(Geometry.rayToBall(eye, SOUTH, 8, orb, 0.5).isEmpty());
        assertTrue(Geometry.rayToBall(eye, new Vector(1, 0, 0), 20, orb, 0.5).isEmpty());
        assertTrue(Geometry.rayToBall(eye, SOUTH.clone().multiply(-1), 20, orb, 0.5).isEmpty());
        assertTrue(Geometry.rayToBall(new Vector(0.6, 0, 0), SOUTH, 20, new Vector(0, 0, -0.5), 0.7).isEmpty());
    }
}
