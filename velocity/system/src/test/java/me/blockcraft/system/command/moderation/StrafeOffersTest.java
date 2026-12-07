package me.blockcraft.system.command.moderation;

import me.blockcraft.common.player.PlayerReference;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StrafeOffersTest {

    private Instant now = Instant.parse("2026-12-07T00:00:00Z");

    @Test
    public void anOfferReachesItsOwnAccountForItsIssuerOnlyWhileRecent() {
        var offers = new StrafeOffers(() -> now);
        var issuer = PlayerReference.known(UUID.randomUUID(), "Mod");
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();

        String firstOffer = offers.offer(issuer, first, "RealAccount", "Shadow");
        String secondOffer = offers.offer(issuer, second, "Shadow", "Shadow");

        assertTrue(StrafeOffers.isOffer(firstOffer));
        assertFalse(StrafeOffers.isOffer("Shadow"));
        assertEquals(Optional.of(new StrafeOffers.Offered(PlayerReference.known(first, "Shadow"), "RealAccount")),
                offers.resolve(issuer, firstOffer));
        assertEquals(Optional.of(new StrafeOffers.Offered(PlayerReference.known(second, "Shadow"), "Shadow")),
                offers.resolve(issuer, secondOffer));
        assertEquals(Optional.empty(), offers.resolve(PlayerReference.known(UUID.randomUUID(), "Other"), firstOffer));
        assertEquals(Optional.empty(), offers.resolve(issuer, "+00000000"));
        now = now.plus(Duration.ofMinutes(5));
        assertEquals(Optional.empty(), offers.resolve(issuer, firstOffer));
    }
}
