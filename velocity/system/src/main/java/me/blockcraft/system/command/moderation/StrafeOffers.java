package me.blockcraft.system.command.moderation;

import me.blockcraft.common.player.PlayerReference;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The {@code /strafe} click a warn at the limit offers carries an offer instead of the player's name, so it reaches the
 * warned account after they left or another player took their nick, and only for the issuer it was offered to.
 */
public final class StrafeOffers {

    private static final Duration LIFETIME = Duration.ofMinutes(5);
    /** Player names never contain it, so a name typed by hand is never taken for an offer. */
    private static final String PREFIX = "+";

    /**
     * {@code target} goes by the name other players knew at the warn, which the punishment's notices show staff who may
     * not see real names; {@code label} is the name the issuer saw.
     */
    public record Offered(PlayerReference target, String label) {
    }

    private record Offer(PlayerReference issuer, Offered offered, Instant offeredAt) {
    }

    private final InstantSource clock;
    private final Map<String, Offer> offers = new ConcurrentHashMap<>();

    public StrafeOffers() {
        this(InstantSource.system());
    }

    StrafeOffers(InstantSource clock) {
        this.clock = clock;
    }

    public static boolean isOffer(String argument) {
        return argument.startsWith(PREFIX);
    }

    /** Returns the offer's id, the argument the issuer's {@code /strafe} clicks carry. */
    public String offer(PlayerReference issuer, UUID account, String label, String publicName) {
        Instant now = clock.instant();
        offers.values().removeIf(offer -> expired(offer, now));
        var offer = new Offer(issuer, new Offered(PlayerReference.known(account, publicName), label), now);
        String id;
        do {
            id = PREFIX + HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt());
        } while (offers.putIfAbsent(id, offer) != null);
        return id;
    }

    /** The offered account while the offer is recent and was made to this issuer. */
    public Optional<Offered> resolve(PlayerReference issuer, String id) {
        Instant now = clock.instant();
        return Optional.ofNullable(offers.get(id))
                .filter(offer -> offer.issuer().equals(issuer) && !expired(offer, now))
                .map(Offer::offered);
    }

    private static boolean expired(Offer offer, Instant now) {
        return !now.isBefore(offer.offeredAt().plus(LIFETIME));
    }
}
