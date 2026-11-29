package me.blockcraft.zombies.game;

import org.junit.Test;

import static org.junit.Assert.*;

public class QuestProgressTest {

    @Test
    public void theQuestRunsItsStepsInOrderOnce() {
        var progress = new QuestProgress();
        assertFalse(progress.underway());
        assertFalse(progress.find(QuestPart.WINCH));
        assertTrue(progress.hook());
        assertTrue(progress.underway());
        assertTrue(progress.find(QuestPart.WINCH));
        assertFalse(progress.find(QuestPart.WINCH));
        assertTrue(progress.find(QuestPart.BOARD));
        assertFalse(progress.repair());
        assertTrue(progress.find(QuestPart.GEARBOX));
        assertEquals(QuestProgress.Step.REPAIR, progress.step());
        assertFalse(progress.depart());
        assertTrue(progress.repair());
        assertTrue(progress.depart());
        assertFalse(progress.depart());
        assertTrue(progress.arrive());
        assertTrue(progress.breakOut());
        assertTrue(progress.rearm());
        assertEquals(QuestProgress.Step.AWAKENING, progress.step());
        assertTrue(progress.breakOut());
        assertTrue(progress.defeat());
        assertFalse(progress.rearm());
        assertFalse(progress.underway());
        assertFalse(progress.hook());
        assertFalse(progress.defeat());
    }
}
