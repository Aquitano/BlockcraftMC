package me.blockcraft.sternenfront.bot;

import org.bukkit.util.Vector;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BotTacticsTest {

    @Test
    public void siegesOnlyHoldingAPostWithAnEnemyInRangeAndFitToStay() {
        assertTrue(BotTactics.sieges(true, true, false, false));
        assertFalse(BotTactics.sieges(false, true, false, false));
        assertFalse(BotTactics.sieges(true, false, false, false));
        assertFalse(BotTactics.sieges(true, true, true, false));
        assertFalse(BotTactics.sieges(true, true, false, true));
    }

    @Test
    public void aGuardContestsItsPostUnlessHurtOrVentingWithCoverAtHand() {
        assertTrue(BotTactics.contests(true, false, false));
        assertTrue(BotTactics.contests(false, true, true));
        assertFalse(BotTactics.contests(true, true, false));
        assertFalse(BotTactics.contests(true, false, true));
    }

    @Test
    public void fightsFromCoverOnlyFitInContactAndNotCommittedToARun() {
        assertTrue(BotTactics.fightsFromCover(true, true, false));
        assertFalse(BotTactics.fightsFromCover(false, true, false));
        assertFalse(BotTactics.fightsFromCover(true, false, false));
        assertFalse(BotTactics.fightsFromCover(true, true, true));
    }

    @Test
    public void onlyASmartBotOutAtItsPeekSuppressesAnEnemyThatDuckedAwayAndOnlyForABurst() {
        assertTrue(BotTactics.suppressesFromPeek(true, true, true, 0, 3));
        assertTrue(BotTactics.suppressesFromPeek(true, true, true, 2, 3));
        assertFalse(BotTactics.suppressesFromPeek(true, true, true, 3, 3));
        assertFalse(BotTactics.suppressesFromPeek(false, true, true, 0, 3));
        assertFalse(BotTactics.suppressesFromPeek(true, false, true, 0, 3));
        assertFalse(BotTactics.suppressesFromPeek(true, true, false, 0, 3));
    }

    @Test
    public void throwsOnlyAtAnEnemyDugInOutsideItsOwnBlast() {
        assertTrue(BotTactics.throwsAt(true, 12, 6));
        assertFalse(BotTactics.throwsAt(false, 12, 6));
        assertFalse(BotTactics.throwsAt(true, 6.5, 6));
        assertFalse(BotTactics.throwsAt(true, 40, 6));
    }

    @Test
    public void raisesAWallOnlyHoldingOpenGroundAgainstANearEnemy() {
        assertTrue(BotTactics.raisesWall(true, false, 12));
        assertFalse(BotTactics.raisesWall(false, false, 12));
        assertFalse(BotTactics.raisesWall(true, true, 12));
        assertFalse(BotTactics.raisesWall(true, false, 3));
        assertFalse(BotTactics.raisesWall(true, false, 30));
    }

    @Test
    public void aLobComesToRestAtItsTargetWhenTheFuseRunsOut() {
        for (double distance : new double[]{6, 12, 18}) {
            var direction = BotTactics.lob(new Vector(distance, -1.6, 0), 1.1, 0.15, 50);
            double angle = Math.asin(direction.getY());
            assertEquals(distance, BotTactics.rest(angle, 1.1, 0.15, -1.6, 50), 1);
        }
        assertTrue(BotTactics.lob(new Vector(6, -1.6, 0), 1.1, 0.15, 50).getY() < 0);
    }

    @Test
    public void lobsFartherTargetsHigherAlongTheirDirection() {
        var near = BotTactics.lob(new Vector(8, -1.6, 0), 0.9, 0.15, 60);
        var far = BotTactics.lob(new Vector(0, -1.6, 16), 0.9, 0.15, 60);
        assertEquals(1, near.length(), 0.001);
        assertEquals(0, far.getX(), 0.001);
        assertTrue(far.getZ() > 0);
        assertTrue(far.getY() > near.getY());
    }
}
