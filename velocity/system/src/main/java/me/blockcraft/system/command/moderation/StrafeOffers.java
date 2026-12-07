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
 * warned account after they left or another player took their nick, and only for the issuer it was offered to. The
 * label is the name that issuer saw, so an issuer who may not see real names is not shown one.
 */
public final class StrafeOffers {

    private static final Duration LIFETIME = Duration.ofMinutes(5);
    /** Player names never contain it, so a name typed by hand is never taken for an offer. */
    private static final String PREFIX = "+";

    private record Offer(PlayerReference issuer, PlayerReference target, Instant offeredAt) {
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
    public String offer(PlayerReference issuer, String label, UUID account) {
        Instant now = clock.instant();
        offers.values().removeIf(offer -> expired(offer, now));
        var offer = new Offer(issuer, PlayerReference.known(account, label), now);
        String id;
        do {
            id = PREFIX + HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt());
        } while (offers.putIfAbsent(id, offer) != null);
        return id;
    }

    /** The offered account, labelled as the issuer saw it, while the offer is recent and was made to this issuer. */
    public Optional<PlayerReference> resolve(PlayerReference issuer, String id) {
        Instant now = clock.instant();
        return Optional.ofNullable(offers.get(id))
                .filter(offer -> offer.issuer().equals(issuer) && !expired(offer, now))
                .map(Offer::target);
    }

    private static boolean expired(Offer offer, Instant now) {
        return !now.isBefore(offer.offeredAt().plus(LIFETIME));
    }
}
