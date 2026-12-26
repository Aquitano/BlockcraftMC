package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class TeamsTest {

    @Test
    public void aLateArrivalTakesTheSmallerSideAndHasAFactionToDeployWith() {
        var teams = new Teams(4);
        teams.join(UUID.randomUUID(), Faction.KOLONIEN);
        var late = UUID.randomUUID();
        assertEquals(Faction.HEGEMONIE, teams.seatLate(late));
        assertEquals(Optional.of(Faction.HEGEMONIE), teams.of(late));
    }
}
