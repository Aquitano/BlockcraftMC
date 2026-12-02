package me.blockcraft.api.game;

import me.blockcraft.api.shop.Unlocks;
import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.TestDatabase;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class PlayerTotalsIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void everyPlayerHasTheirCoinsStatsAndUnlocksUnderThePrefixes() {
        var db = database.db();
        db.migrate();
        var veteran = UUID.randomUUID();
        var newcomer = UUID.randomUUID();
        new CoinsRepository(db).add(veteran, "Veteran", 50);
        var bedwars = new StatsRepository(db, StatsTable.BEDWARS);
        bedwars.add(List.of(new StatsRepository.Row(veteran, "Veteran", new Stats(1, 1, 0, 0, 10))));
        bedwars.add(List.of(new StatsRepository.Row(veteran, "Veteran", new Stats(2, 0, 1, 0, 30)),
                new StatsRepository.Row(UUID.randomUUID(), "Rival", new Stats(0, 1, 0, 1, 0))));
        var unlocks = new Unlocks(db);
        unlocks.unlock(veteran, "achievement.bedwars.first-win");

        assertEquals(Map.of(veteran, Set.of("achievement.quicksg.first-win")), unlocks.unlock(Map.of(
                veteran, List.of("achievement.bedwars.first-win", "achievement.quicksg.first-win"),
                newcomer, List.of())));
        unlocks.unlock(veteran, "lobby.head.mario");

        var totals = new PlayerTotals(db).of(List.of(veteran, newcomer), List.of(StatsTable.BEDWARS, StatsTable.SKYWARS),
                List.of("achievement.", "tag."));
        assertEquals(new PlayerTotals.Totals(50, Map.of(StatsTable.BEDWARS, new Stats(3, 1, 1, 0, 40)),
                Set.of("achievement.bedwars.first-win", "achievement.quicksg.first-win")), totals.get(veteran));
        assertEquals(new PlayerTotals.Totals(0, Map.of(), Set.of()), totals.get(newcomer));
    }
}
