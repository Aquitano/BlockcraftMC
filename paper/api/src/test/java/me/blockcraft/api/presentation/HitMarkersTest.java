package me.blockcraft.api.presentation;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HitMarkersTest {

    @Test
    public void aStrongerMarkerOutlastsWeakerHitsWithinItsWindow() {
        var track = new HitMarkers.Track();
        track.hit(HitMarker.WEAK, 0, 8);
        track.hit(HitMarker.HIT, 4, 8);
        assertEquals(Optional.of(HitMarker.WEAK), track.showing(7));
        assertEquals("a weaker hit does not renew it", 1, track.ticksLeft(7));
        track.hit(HitMarker.KILL, 5, 8);
        assertEquals(Optional.of(HitMarker.KILL), track.showing(12));
        track.hit(HitMarker.HIT, 13, 8);
        assertEquals("once it lapses a weaker one shows", Optional.of(HitMarker.HIT), track.showing(13));
    }

    @Test
    public void aMarkerIsDrawnOnceUntilRenewedAndNotAfterItLapses() {
        var track = new HitMarkers.Track();
        track.hit(HitMarker.HIT, 0, 8);
        assertEquals(Optional.of(HitMarker.HIT), track.take(0));
        assertEquals(Optional.empty(), track.take(1));
        track.hit(HitMarker.HIT, 4, 8);
        assertEquals("an equal hit renews it", Optional.of(HitMarker.HIT), track.take(4));
        assertEquals(Optional.of(HitMarker.HIT), track.showing(11));
        assertEquals(Optional.empty(), track.showing(12));
        assertEquals(Optional.empty(), track.take(12));
        assertEquals(0, track.ticksLeft(20));
    }

    @Test
    public void theHitsOfOneShotSoundAndDrawOnceUnlessAStrongerOneComes() {
        var track = new HitMarkers.Track();
        assertTrue(track.hit(HitMarker.HIT, 0, 8));
        assertFalse(track.hit(HitMarker.HIT, 0, 8));
        assertEquals(Optional.of(HitMarker.HIT), track.take(0));
        assertFalse(track.hit(HitMarker.HIT, 0, 8));
        assertEquals(Optional.empty(), track.take(0));
        assertTrue(track.hit(HitMarker.HEADSHOT, 0, 8));
        assertEquals(Optional.of(HitMarker.HEADSHOT), track.take(0));
        assertFalse(track.hit(HitMarker.HIT, 0, 8));
        assertTrue("the next shot sounds again", track.hit(HitMarker.HIT, 1, 8));
    }
}
