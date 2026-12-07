package me.blockcraft.system.command.moderation;

import me.blockcraft.common.player.PlayerReference;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code /strafe} click a warn at the limit offers names the player as the issuer saw them, a nick perhaps, which
 * nothing resolves once that player has left. The name is bound here to the warned account for that issuer, so the
 * follow-up reaches the account without showing its name to an issuer who may not see it.
 */
public final class StrafeShortcuts {

    private static final Duration LIFETIME = Duration.ofMinutes(5);

    private record Shortcut(String label, UUID account, Instant offeredAt) {
    }

    private final InstantSource clock;
    private final Map<PlayerReference, Shortcut> offered = new ConcurrentHashMap<>();

    public StrafeShortcuts() {
        this(InstantSource.system());
    }

    StrafeShortcuts(InstantSource clock) {
        this.clock = clock;
    }

    public void offer(PlayerReference issuer, String label, UUID account) {
        offered.put(issuer, new Shortcut(label, account, clock.instant()));
    }

    /** The account the issuer was last offered under that name, while the offer is recent. */
    public Optional<PlayerReference> resolve(PlayerReference issuer, String name) {
        return Optional.ofNullable(offered.get(issuer))
                .filter(shortcut -> shortcut.label().equalsIgnoreCase(name))
                .filter(shortcut -> clock.instant().isBefore(shortcut.offeredAt().plus(LIFETIME)))
                .map(shortcut -> PlayerReference.known(shortcut.account(), shortcut.label()));
    }
}
