package me.blockcraft.lobby.daily;

import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.TestDatabase;
import org.junit.Rule;
import org.junit.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;

public class DailyRewardTableIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void concurrentClaimsPayADayOnceAndTheNextDayRaisesTheStreak() throws Exception {
        var db = database.db();
        db.migrate();
        var table = new DailyRewardTable(db, new DailyRewards(List.of(10, 20), 3, "skin"));
        var player = UUID.randomUUID();
        var monday = LocalDate.of(2026, 12, 7);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var claims = IntStream.range(0, 8).<Callable<Optional<DailyRewards.Today>>>mapToObj(index ->
                    () -> table.claim(player, "Player", monday)).toList();
            long paid = 0;
            for (var claim : pool.invokeAll(claims)) {
                paid += claim.get().stream().count();
            }
            assertEquals(1, paid);
        }
        assertEquals(Optional.of(new DailyRewards.Today(2, 20, false)), table.claim(player, "Player", monday.plusDays(1)));
        assertEquals(30, new CoinsRepository(db).get(player));
    }
}
