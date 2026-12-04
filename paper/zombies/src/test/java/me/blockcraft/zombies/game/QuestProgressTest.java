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
        assertFalse(progress.board());
        assertTrue(progress.repair());
        assertFalse(progress.depart());
        assertTrue(progress.board());
        assertFalse(progress.holdsRun());
        assertTrue(progress.depart());
        assertTrue(progress.holdsRun());
        assertFalse(progress.depart());
        assertTrue(progress.breakOut());
        assertTrue(progress.rearm());
        assertEquals(QuestProgress.Step.AWAKENING, progress.step());
        assertTrue(progress.holdsRun());
        assertTrue(progress.breakOut());
        assertTrue(progress.defeat());
        assertFalse(progress.holdsRun());
        assertFalse(progress.rearm());
        assertFalse(progress.underway());
        assertFalse(progress.hook());
        assertFalse(progress.defeat());
    }
}
