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
    public void aShockwaveHitsWhoeverItReachesOnTheGroundButPassesBeneathAJump() {
        assertTrue(Geometry.onRing(BOSS, 5, 0.6, new Vector(5.4, 64, 0)));
        assertFalse(Geometry.onRing(BOSS, 5, 0.6, new Vector(3, 64, 0)));
        assertFalse(Geometry.onRing(BOSS, 5, 0.6, new Vector(5, 64.8, 0)));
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
