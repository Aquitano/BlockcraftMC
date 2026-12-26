package me.blockcraft.api.game;

import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.common.elo.EloFormula;
import me.blockcraft.common.elo.EloRepository;
import me.blockcraft.common.elo.Season;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class StatsRepositoryIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void everyPlayerReadsTheirNumbersAndRatingOfTheSeasonInOneStatement() {
        var db = database.db();
        db.migrate();
        var veteran = UUID.randomUUID();
        var rival = UUID.randomUUID();
        var newcomer = UUID.randomUUID();
        var duel = new StatsRepository(db, StatsTable.DUELL);
        duel.add(List.of(new StatsRepository.Row(veteran, "Veteran", new Stats(3, 1, 1, 0, 20))));
        var season = new Season(2026, 4);
        var match = new EloRepository(db, new EloFormula(1000, 32)).settle(veteran, "Veteran", rival, "Rival", season);

        var ranked = duel.get(List.of(veteran, rival, newcomer), Optional.of(season));
        var unranked = duel.get(List.of(veteran), Optional.empty());

        assertEquals(new StatsRepository.Numbers(new Stats(3, 1, 1, 0, 20), Optional.of(match.winner())), ranked.get(veteran));
        assertEquals(new StatsRepository.Numbers(Stats.EMPTY, Optional.of(match.loser())), ranked.get(rival));
        assertEquals(new StatsRepository.Numbers(Stats.EMPTY, Optional.empty()), ranked.get(newcomer));
        assertEquals(new StatsRepository.Numbers(new Stats(3, 1, 1, 0, 20), Optional.empty()), unranked.get(veteran));
    }
}
