package me.blockcraft.ttt.game;

import me.blockcraft.common.db.TestDatabase;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class KarmaRepositoryIntegrationTest {

    private static final Karma RULES = new Karma(1000, 1000, 100, 20, 30, 0.5);

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void twoServersAddingToTheSamePlayerKeepBothChangesWithinTheClamp() {
        database.db().migrate();
        var player = UUID.randomUUID();
        var newcomer = UUID.randomUUID();
        try (var secondDb = database.connect("ttt2")) {
            var ttt = new KarmaRepository(database.db());
            var ttt2 = new KarmaRepository(secondDb);

            ttt.add(Map.of(player, -100), RULES);
            ttt2.add(Map.of(player, -40), RULES);
            assertEquals(Map.of(player, 860, newcomer, 1000), ttt.get(List.of(player, newcomer), RULES));

            ttt.add(Map.of(player, 500), RULES);
            assertEquals(Map.of(player, 1000), ttt2.get(List.of(player), RULES));
            ttt2.add(Map.of(player, -2000), RULES);
            assertEquals(Map.of(player, 0), ttt.get(List.of(player), RULES));
        }
    }
}
