package me.blockcraft.api.game;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OutTitlesTest {

    private final OutTitles titles = new OutTitles();
    private final UUID player = UUID.randomUUID();

    @Test
    public void aDeathThatNamedItsKillerNeedsNoOutTitleWhenThePlayerIsOutOnlyAtTheRespawn() {
        titles.killerNamed(player);
        titles.eliminated(player);
        titles.respawned(player);

        assertFalse(titles.takeUntitled(player));
    }

    @Test
    public void aRespawnEndsTheDeathSoALaterOutWithoutAKillerIsTitled() {
        titles.killerNamed(player);
        titles.respawned(player);
        titles.eliminated(player);

        assertTrue(titles.takeUntitled(player));
        assertFalse(titles.takeUntitled(player));
    }
}
