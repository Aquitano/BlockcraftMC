package me.blockcraft.zombies.game;

import org.junit.Test;

import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BoardingTest {

    private static final UUID ANNA = new UUID(0, 1);
    private static final UUID BEN = new UUID(0, 2);
    private static final UUID CARLA = new UUID(0, 3);

    @Test
    public void theLiftLeavesOnceEveryoneOnTheirFeetHasStoodOnItForTheCountdown() {
        var boarding = new Boarding(100);
        var waiting = boarding.check(Set.of(ANNA, BEN), Set.of(ANNA), 0);
        assertEquals(1, waiting.aboard());
        assertEquals(2, waiting.needed());
        assertFalse(waiting.counting());
        assertEquals(OptionalInt.of(100), boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 10).left());
        assertFalse(boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 105).leaves());
        assertTrue(boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 110).leaves());
    }

    @Test
    public void steppingOffStopsTheCountdownAndComingBackStartsItAfresh() {
        var boarding = new Boarding(100);
        boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 0);
        var stepped = boarding.check(Set.of(ANNA, BEN), Set.of(BEN), 50);
        assertFalse(stepped.counting());
        assertEquals(1, stepped.aboard());
        assertEquals(OptionalInt.of(100), boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 60).left());
    }

    @Test
    public void theDownedRideAlongWithoutHoldingAnyoneUpAndWhoeverQuitsIsNoLongerAwaited() {
        var downed = new Boarding(100).check(Set.of(ANNA, BEN), Set.of(ANNA, BEN, CARLA), 0);
        assertTrue(downed.counting());
        assertEquals(2, downed.needed());
        var boarding = new Boarding(100);
        assertFalse(boarding.check(Set.of(ANNA, BEN, CARLA), Set.of(ANNA, BEN), 0).counting());
        assertTrue(boarding.check(Set.of(ANNA, BEN), Set.of(ANNA, BEN), 5).counting());
    }
}
