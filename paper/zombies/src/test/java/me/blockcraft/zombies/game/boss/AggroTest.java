package me.blockcraft.zombies.game.boss;

import org.junit.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.*;

public class AggroTest {

    private static final Aggro.Rules RULES = new Aggro.Rules(0.5, 0.3, 0.2, 200, 24);
    private static final UUID SNIPER = UUID.randomUUID();
    private static final UUID TANK = UUID.randomUUID();

    @Test
    public void whoeverDealsTheDamageDrawsItOverWhoeverStandsClose() {
        var aggro = new Aggro(RULES);
        var fighters = List.of(new Aggro.Candidate(TANK, 2), new Aggro.Candidate(SNIPER, 20));
        assertEquals(Optional.of(TANK), aggro.pick(fighters, 0, () -> 0.5));
        aggro.dealt(SNIPER, 300, 0);
        aggro.dealt(TANK, 30, 0);
        assertEquals(Optional.of(SNIPER), aggro.pick(fighters, 10, () -> 0.5));
        assertEquals(300 / 330.0, aggro.share(SNIPER), 1e-9);
    }

    @Test
    public void damageOlderThanItsWindowIsForgotten() {
        var aggro = new Aggro(RULES);
        aggro.dealt(SNIPER, 300, 0);
        var fighters = List.of(new Aggro.Candidate(TANK, 2), new Aggro.Candidate(SNIPER, 20));
        assertEquals(Optional.of(SNIPER), aggro.pick(fighters, 199, () -> 0.5));
        assertEquals(Optional.of(TANK), aggro.pick(fighters, 200, () -> 0.5));
        assertTrue(aggro.pick(List.of(), 200, () -> 0.5).isEmpty());
    }
}
