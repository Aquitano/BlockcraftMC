package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.Blow;
import org.junit.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.Assert.*;

public class StanceTest {

    private static final Stance.Rules RULES = new Stance.Rules(100, 125, 5, 120, 0.4, 0.25, 60, 0.6, 500, 0.06, Optional.empty(),
            Map.of(Blow.Kind.PELLET, 0.25, Blow.Kind.FLAME, 0.1, Blow.Kind.BURN, 0.0, Blow.Kind.KNIFE, 4.0, Blow.Kind.GRENADE, 6.0), 0.5);

    @Test
    public void blowsWearItByTheirKindAndHyperarmourLetsOnlyAQuarterThrough() {
        var stance = new Stance(RULES, 1, 0);
        stance.take(Blow.Kind.PELLET, 7, false, false, 0);
        assertEquals(98.25, stance.points(), 1e-9);
        stance.take(Blow.Kind.KNIFE, 1, true, true, 1);
        assertEquals(97.125, stance.points(), 1e-9);
        stance.take(Blow.Kind.BURN, 10, false, false, 2);
        assertEquals(97.125, stance.points(), 1e-9);
    }

    @Test
    public void aCoreShotWearsThreeTimesABodyShotAndEachFighterBeyondTheFirstAdds125() {
        var stance = new Stance(RULES, 1, 0);
        stance.take(Blow.Kind.PELLET, 1, true, false, 0);
        assertEquals(99.25, stance.points(), 1e-9);
        assertEquals(225, new Stance(RULES, 2, 0).full(), 1e-9);
        assertEquals(475, new Stance(RULES, 4, 0).full(), 1e-9);
    }

    @Test
    public void onlyTheBlowThatWearsItOutSaysSo() {
        var stance = new Stance(RULES, 1, 0);
        stance.set(0.05, 0);
        assertFalse(stance.take(Blow.Kind.KNIFE, 1, false, false, 1));
        assertTrue(stance.take(Blow.Kind.KNIFE, 1, false, false, 2));
        assertFalse(stance.take(Blow.Kind.KNIFE, 1, false, false, 3));
    }

    @Test
    public void itComesBackOnlyOnceLeftAloneForItsDelay() {
        var stance = new Stance(RULES, 1, 0);
        stance.take(Blow.Kind.GRENADE, 2, false, false, 0);
        for (int tick = 1; tick < 120; tick++) {
            stance.tick(tick);
        }
        assertEquals(88, stance.points(), 1e-9);
        for (int tick = 120; tick < 140; tick++) {
            stance.tick(tick);
        }
        assertEquals(93, stance.points(), 1e-9);
    }

    @Test
    public void wornOutItCollapsesRisesWithItsRefillAndCannotCollapseAgainForAWhile() {
        var stance = new Stance(RULES, 1, 0);
        stance.set(0, 0);
        assertTrue(stance.spent(0));
        stance.collapse(0);
        assertFalse(stance.spent(10));
        stance.take(Blow.Kind.GRENADE, 1, false, false, 10);
        assertEquals(0, stance.points(), 1e-9);
        assertTrue(stance.collapsed(59));
        assertFalse(stance.collapsed(60));
        stance.rise(60);
        assertEquals(60, stance.points(), 1e-9);
        stance.set(0, 61);
        assertFalse(stance.spent(559));
        assertTrue(stance.spent(560));
    }

    @Test
    public void onlyTheFirstKnifeIntoTheCoreOfACollapsedBossIsARiposte() {
        var stance = new Stance(RULES, 1, 0);
        assertFalse(stance.ripostes(Blow.Kind.KNIFE, true, 0));
        stance.collapse(0);
        assertFalse(stance.ripostes(Blow.Kind.PELLET, true, 1));
        assertFalse(stance.ripostes(Blow.Kind.KNIFE, false, 1));
        assertTrue(stance.ripostes(Blow.Kind.KNIFE, true, 2));
        assertFalse(stance.ripostes(Blow.Kind.KNIFE, true, 3));
        stance.rise(60);
        stance.collapse(400);
        assertTrue(stance.ripostes(Blow.Kind.KNIFE, true, 401));
    }
}
