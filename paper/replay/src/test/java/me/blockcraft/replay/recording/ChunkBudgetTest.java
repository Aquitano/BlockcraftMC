package me.blockcraft.replay.recording;

import me.blockcraft.replay.recording.ChunkBudget.Admission;
import me.blockcraft.replay.recording.MatchRecorder.ChunkKey;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class ChunkBudgetTest {

    private static final UUID WORLD = UUID.randomUUID();

    @Test
    public void chunksAroundPlayersNeverCrowdOutThePlayArea() {
        var area = List.of(chunk(0, 0), chunk(1, 0), chunk(2, 0));
        var budget = new ChunkBudget(4, area);

        assertEquals(Admission.ADDED, budget.admit(chunk(-1, 0)));
        assertEquals(Admission.SKIPPED, budget.admit(chunk(-1, 1)));
        area.forEach(key -> assertEquals(Admission.ADDED, budget.admit(key)));

        budget.forget(chunk(-1, 0));
        assertEquals(Admission.ADDED, budget.admit(chunk(-1, 1)));
    }

    @Test
    public void aRoundWithoutAPlayAreaEndsAtTheLimit() {
        var budget = new ChunkBudget(2, List.of());

        assertEquals(Admission.ADDED, budget.admit(chunk(0, 0)));
        assertEquals(Admission.ADDED, budget.admit(chunk(0, 1)));
        assertEquals(Admission.FULL, budget.admit(chunk(0, 2)));
    }

    private static ChunkKey chunk(int x, int z) {
        return new ChunkKey(WORLD, x, z);
    }
}
