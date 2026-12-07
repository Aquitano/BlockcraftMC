package me.blockcraft.system.command.moderation;

import me.blockcraft.common.player.PlayerReference;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class StrafeShortcutsTest {

    private Instant now = Instant.parse("2026-12-07T00:00:00Z");

    @Test
    public void anOfferedNickReachesTheWarnedAccountForItsIssuerOnlyWhileRecent() {
        var shortcuts = new StrafeShortcuts(() -> now);
        var issuer = PlayerReference.known(UUID.randomUUID(), "Mod");
        var account = UUID.randomUUID();

        shortcuts.offer(issuer, "Shadow", account);

        assertEquals(Optional.of(PlayerReference.known(account, "Shadow")), shortcuts.resolve(issuer, "shadow"));
        assertEquals(Optional.empty(), shortcuts.resolve(PlayerReference.known(UUID.randomUUID(), "Other"), "Shadow"));
        assertEquals(Optional.empty(), shortcuts.resolve(issuer, "Someone"));
        now = now.plus(Duration.ofMinutes(5));
        assertEquals(Optional.empty(), shortcuts.resolve(issuer, "Shadow"));
    }
}
