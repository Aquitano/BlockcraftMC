package me.blockcraft.sternenfront.game;

import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.sternenfront.game.Career.Earned;
import me.blockcraft.sternenfront.game.Career.Standing;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

public class CareerIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void aRoundReturnsEachFightersStandingFromBeforeItAndAddsToIt() {
        database.db().migrate();
        var career = new Career(null, null, database.db(), List.of(0L));
        var veteran = UUID.randomUUID();
        var recruit = UUID.randomUUID();
        career.bank(Map.of(veteran, new Earned("Veteran", 120)));

        var before = career.bank(Map.of(veteran, new Earned("Veteran", 80), recruit, new Earned("Recruit", 40)));

        assertEquals(Map.of(veteran, new Standing(120, 120), recruit, new Standing(0, 0)), before);
        assertEquals(Map.of(veteran, new Standing(200, 120), recruit, new Standing(40, 40)),
                database.db().queryList("SELECT player_uuid, points, best_round FROM bc_sternenfront_career",
                                row -> Map.entry(row.getObject("player_uuid", UUID.class),
                                        new Standing(row.getLong("points"), row.getInt("best_round"))))
                        .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    }
}
