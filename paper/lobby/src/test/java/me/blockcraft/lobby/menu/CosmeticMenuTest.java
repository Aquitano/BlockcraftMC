package me.blockcraft.lobby.menu;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class CosmeticMenuTest {

    @Test
    public void choicesAreCentredInEachRowAndKeepClearOfTheRemoveAndExitSlots() {
        assertEquals(List.of(2, 3, 4), CosmeticMenu.layout(3, 1));
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), CosmeticMenu.layout(7, 1));
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 12, 13, 14), CosmeticMenu.layout(12, 3));
        assertEquals(List.of(18, 19, 20, 21, 22, 23, 24), CosmeticMenu.layout(25, 3).subList(18, 25));
    }
}
