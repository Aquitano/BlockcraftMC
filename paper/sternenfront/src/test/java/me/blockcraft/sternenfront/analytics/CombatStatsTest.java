package me.blockcraft.sternenfront.analytics;

import me.blockcraft.sternenfront.analytics.CombatStats.Unit;
import org.junit.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class CombatStatsTest {

    private static final int QUIET_TICKS = 30;
    private static final int GAP_TICKS = 120;

    private final CombatStats stats = new CombatStats(QUIET_TICKS, GAP_TICKS);

    @Test
    public void reactionTimesReportTheirNearestRankMedianAndNinetiethPercentile() {
        for (int ticks : new int[] {40, 4, 8, 12, 16, 20, 24, 28, 32, 36}) {
            stats.botReacted(Unit.HEAVY, ticks);
        }
        var heavy = stats.report(0, "round-end").bots().get("heavy");
        assertEquals(new CombatStats.Distribution(10, 1.0, 1.8), heavy.reactionSeconds());
        assertEquals(new CombatStats.Distribution(0, 0, 0), stats.report(0, "round-end").bots().get("scout").reactionSeconds());
    }

    @Test
    public void aBotCirclesOnlyWhileItSeesAnEnemyItCouldShootMovesAndHasNotFired() {
        stats.botLived(Unit.SOLDIER, 4, true, true, true, QUIET_TICKS + 1, false);
        stats.botLived(Unit.SOLDIER, 4, true, true, true, QUIET_TICKS, false);
        stats.botLived(Unit.SOLDIER, 4, false, true, true, 500, false);
        stats.botLived(Unit.SOLDIER, 4, true, false, true, 500, false);
        stats.botLived(Unit.SOLDIER, 4, true, true, false, 500, true);
        var soldier = stats.report(0, "round-end").bots().get("soldier");
        assertEquals(1.0, soldier.fieldSeconds(), 0);
        assertEquals(0.2, soldier.circlingSeconds(), 0);
        assertEquals(0.2, soldier.exposedUnderFireSeconds(), 0);
    }

    @Test
    public void aKillTakesAsLongAsItsFightAndAPauseStartsANewOne() {
        var player = UUID.randomUUID();
        stats.botDamagedPlayer(Unit.HEAVY, player, Unit.SOLDIER, 5, 100);
        stats.botDamagedPlayer(Unit.HEAVY, player, Unit.SOLDIER, 5, 100 + GAP_TICKS + 1);
        stats.botDamagedPlayer(Unit.SOLDIER, player, Unit.SOLDIER, 10, 100 + GAP_TICKS + 21);
        stats.botKilledPlayer(Unit.SOLDIER, player, Unit.SOLDIER, 100 + GAP_TICKS + 21);
        var report = stats.report(0, "round-end");
        assertEquals(new CombatStats.Distribution(1, 1.0, 1.0), report.bots().get("soldier").timeToKillSeconds());
        assertEquals(10.0, report.bots().get("heavy").damageToPlayers(), 0);
        assertEquals(20.0, report.players().get("soldier").damageFromBots(), 0);
        assertEquals(1, report.players().get("soldier").deathsToBots());
    }

    @Test
    public void aHeroLifeNamesWhatEndedItAndWhatHurtIt() {
        var fallen = UUID.randomUUID();
        var alive = UUID.randomUUID();
        stats.heroBegan(fallen, "jedi", "kolonien", 100);
        stats.heroDamaged(fallen, "bot:heavy", 40);
        stats.heroDamaged(fallen, "bot:soldier", 20);
        stats.heroEnded(fallen, "bot:heavy", 300);
        stats.heroEnded(fallen, "left", 320);
        stats.heroBegan(alive, "sith", "hegemonie", 400);
        var heroes = stats.report(500, "round-end").heroes();
        assertEquals(new CombatStats.HeroLife("jedi", "kolonien", 10, 60, 6, "bot:heavy", Map.of("bot:heavy", 40.0, "bot:soldier", 20.0)),
                heroes.get(0));
        assertEquals(new CombatStats.HeroLife("sith", "hegemonie", 5, 0, 0, "round-end", Map.of()), heroes.get(1));
    }
}
