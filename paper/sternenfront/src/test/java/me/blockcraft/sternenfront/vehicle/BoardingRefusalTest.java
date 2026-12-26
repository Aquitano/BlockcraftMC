package me.blockcraft.sternenfront.vehicle;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class BoardingRefusalTest {

    @Test
    public void anEnemySpeederSaysSoBeforeItSaysItIsTaken() {
        assertEquals(Optional.of(BoardingRefusal.ENEMY), BoardingRefusal.of(false, true));
        assertEquals(Optional.of(BoardingRefusal.ENEMY), BoardingRefusal.of(false, false));
        assertEquals(Optional.of(BoardingRefusal.OCCUPIED), BoardingRefusal.of(true, true));
        assertEquals(Optional.empty(), BoardingRefusal.of(true, false));
    }
}
