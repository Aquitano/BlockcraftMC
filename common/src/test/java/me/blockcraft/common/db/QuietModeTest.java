package me.blockcraft.common.db;

import org.junit.Before;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static me.blockcraft.common.db.QuietMode.State.ACTIVE;
import static me.blockcraft.common.db.QuietMode.State.QUIET;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuietModeTest {

    private static final Instant START = Instant.parse("2026-12-07T03:00:00Z");

    private final QuietMode quiet = new QuietMode(Duration.ofSeconds(60));
    private final List<QuietMode.State> heard = new ArrayList<>();

    @Before
    public void listen() {
        quiet.subscribe(heard::add);
    }

    @Test
    public void goesQuietOnceNobodyWasThereForTheWholeSpell() {
        quiet.observe(false, START);
        quiet.observe(false, START.plusSeconds(59));
        assertFalse(quiet.quiet());

        quiet.observe(false, START.plusSeconds(60));
        quiet.observe(false, START.plusSeconds(120));
        assertTrue(quiet.quiet());
        assertEquals(List.of(QUIET), heard);
    }

    @Test
    public void aPlayerStartsTheSpellAgain() {
        quiet.observe(false, START);
        quiet.observe(true, START.plusSeconds(50));
        quiet.observe(false, START.plusSeconds(55));

        quiet.observe(false, START.plusSeconds(114));
        assertFalse(quiet.quiet());
        quiet.observe(false, START.plusSeconds(115));
        assertTrue(quiet.quiet());
    }

    @Test
    public void wakesAsSoonAsAPlayerIsThere() {
        quiet.observe(false, START);
        quiet.observe(false, START.plusSeconds(60));

        quiet.observe(true, START.plusSeconds(61));
        assertFalse(quiet.quiet());
        assertEquals(List.of(QUIET, ACTIVE), heard);
    }

    @Test
    public void zeroKeepsTheProcessActive() {
        var never = new QuietMode(Duration.ZERO);
        never.observe(false, START);
        never.observe(false, START.plus(Duration.ofDays(1)));

        assertFalse(never.quiet());
    }
}
