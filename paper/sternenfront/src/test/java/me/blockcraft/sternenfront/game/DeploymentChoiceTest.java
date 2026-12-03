package me.blockcraft.sternenfront.game;

import me.blockcraft.client.protocol.Heat;
import me.blockcraft.sternenfront.hero.Hero;
import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.*;

public class DeploymentChoiceTest {

    @Test
    public void failedDeploymentRequiresConfirmationAndRearmsAutomaticDeployment() {
        var choosing = Fighter.Choosing.begin(100, 300).pick(Optional.of(Hero.JEDI)).choose(new Spawn.Post(1));
        var retry = choosing.retry(650);
        assertFalse(retry.manualReady(350));
        assertTrue(retry.confirmedHero().isEmpty());
        assertEquals(650, retry.autoTick());
        assertEquals(choosing.chosen(), retry.chosen());
        assertEquals(choosing.hero(), retry.hero());
        assertTrue(retry.choose(new Spawn.Headquarters()).manualReady(350));
    }

    @Test
    public void selectingAHeroDoesNotAuthorizeAutomaticPayment() {
        var choosing = Fighter.Choosing.begin(100, 300).pick(Optional.of(Hero.JEDI));
        assertTrue(choosing.confirmedHero().isEmpty());
        assertFalse(choosing.manualReady(300));
        var confirmed = choosing.choose(new Spawn.Post(1));
        assertFalse(confirmed.manualReady(99));
        assertTrue(confirmed.manualReady(100));
        assertEquals(Optional.of(Hero.JEDI), confirmed.confirmedHero());
    }

    @Test
    public void changingPaidChoiceKeepsTheSpawnButRequiresNewConfirmation() {
        var choosing = Fighter.Choosing.begin(100, 300).choose(new Spawn.Headquarters());
        var hero = choosing.pick(Optional.of(Hero.JEDI));
        assertEquals(choosing.chosen(), hero.chosen());
        assertTrue(hero.confirmedHero().isEmpty());
        assertFalse(hero.manualReady(100));
        var confirmed = hero.choose(new Spawn.Headquarters());
        assertEquals(Optional.of(Hero.JEDI), confirmed.pick(Optional.of(Hero.JEDI)).confirmedHero());
        assertTrue(confirmed.pick(Optional.of(Hero.COMMANDER)).confirmedHero().isEmpty());
        assertTrue(confirmed.pick(Optional.empty()).confirmedHero().isEmpty());
    }

    @Test
    public void aMarkerNeverConfirmsAPaidUnitAndKeepsOnlyTheConfirmedDestination() {
        var headquarters = new Spawn.Headquarters();
        var free = Fighter.Choosing.begin(100, 300).mark(headquarters);
        assertTrue(free.manualReady(100));

        var aimed = Fighter.Choosing.begin(100, 300).pick(Optional.of(Hero.JEDI)).mark(headquarters);
        assertEquals(Optional.of(headquarters), aimed.chosen());
        assertTrue(aimed.mark(headquarters).confirmedHero().isEmpty());

        var confirmed = aimed.choose(headquarters);
        assertEquals(Optional.of(Hero.JEDI), confirmed.mark(headquarters).confirmedHero());
        var moved = confirmed.mark(new Spawn.Post(1));
        assertEquals(Optional.of(new Spawn.Post(1)), moved.chosen());
        assertTrue(moved.confirmedHero().isEmpty());
        assertFalse(moved.manualReady(300));
    }

    @Test
    public void aSpawnTheGameSubstitutesCostsAPaidUnitItsConfirmationAndLeavesAFreeClassQueued() {
        var substitute = new Spawn.Headquarters();
        var paid = Fighter.Choosing.begin(100, 300).pick(Optional.of(Hero.JEDI)).choose(new Spawn.Post(1)).reroute(substitute);
        assertEquals(Optional.of(substitute), paid.chosen());
        assertEquals(Optional.of(Hero.JEDI), paid.hero());
        assertTrue(paid.confirmedHero().isEmpty());
        assertFalse(paid.manualReady(300));
        assertEquals(Optional.of(Hero.JEDI), paid.choose(substitute).confirmedHero());

        var free = Fighter.Choosing.begin(100, 300).choose(new Spawn.Post(1));
        assertEquals(free, free.reroute(substitute));
    }

    @Test
    public void theDeployButtonConfirmsOnlyTheOrderItsScreenShowed() {
        var post = new Spawn.Post(1);
        var choosing = Fighter.Choosing.begin(100, 300).pick(Optional.of(Hero.JEDI));
        var displayed = choosing.order(post);
        assertEquals(Optional.of(Hero.JEDI), choosing.confirm(displayed, choosing.order(post)).orElseThrow().confirmedHero());
        assertEquals(Optional.of(post), choosing.confirm(displayed, choosing.order(post)).orElseThrow().chosen());

        assertTrue(choosing.confirm(displayed, choosing.order(new Spawn.Headquarters())).isEmpty());
        var other = choosing.pick(Optional.of(Hero.COMMANDER));
        assertTrue(other.confirm(displayed, other.order(post)).isEmpty());
    }

    @Test
    public void planningExtendsTheAutomaticDeploymentAndNeverShortensIt() {
        var choosing = Fighter.Choosing.begin(100, 160).choose(new Spawn.Post(1)).pick(Optional.of(Hero.JEDI));
        var planning = choosing.extend(400);
        assertEquals(400, planning.autoTick());
        assertEquals(400, planning.extend(300).autoTick());
        assertEquals(choosing.chosen(), planning.chosen());
        assertEquals(choosing.hero(), planning.hero());
        assertFalse(planning.manualReady(400));
    }

    @Test
    public void aDeathOpensTheMapAndTheOpenViewOutlastsEveryChoice() {
        var choosing = Fighter.Choosing.begin(100, 300);
        assertEquals(Fighter.Choosing.Step.SPAWN, choosing.step());
        var units = choosing.show(Fighter.Choosing.Step.UNIT);
        assertEquals(Fighter.Choosing.Step.UNIT, units.pick(Optional.of(Hero.JEDI)).extend(500).choose(new Spawn.Post(1)).retry(650).step());
    }

    @Test
    public void aNewLifeKeepsTheFreeClassWithoutRepurchasingTheLastHero() {
        var fighter = new Fighter(new Heat.Rules(5, 1, 20, 0.2, 0.25), ability -> new Charges(1, 1));
        fighter.combatClass(CombatClass.MEDIC);
        fighter.hero(Optional.of(Hero.JEDI));
        fighter.choosing(Optional.of(Fighter.Choosing.begin(100, 50)));
        assertEquals(CombatClass.MEDIC, fighter.combatClass());
        assertTrue(fighter.choosing().orElseThrow().confirmedHero().isEmpty());
        assertEquals(100, fighter.choosing().orElseThrow().autoTick());
    }
}
