package me.blockcraft.system.moderation;

import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerLookup.Target;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemPermissions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PunishmentNoticeIntegrationTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void staffWhoMayNotSeeRealNamesReadTheNameAnOfflineTargetWasChosenBy() {
        var db = database.db();
        db.migrate();
        var proxy = new FakeProxy();
        var lead = proxy.join("Lead", SystemPermissions.KICK, SystemPermissions.SEE_NICKS);
        var moderator = proxy.join("Moderator", SystemPermissions.KICK);
        var messages = Messages.load(folder.getRoot().toPath(), () -> getClass().getResourceAsStream("/messages.yml"));
        var service = new PunishmentService(proxy.server, new PunishmentRepository(db), messages, new PlayerChoices(null),
                new PlayerVisibility(proxy.server));

        service.replace(new Target(UUID.randomUUID(), "RealAccount", Optional.empty()), "Shadow", PunishmentType.BAN,
                "Hacking", PlayerReference.named("Console"), Optional.empty());

        assertTrue(read(proxy, lead).contains("RealAccount"));
        assertTrue(read(proxy, moderator).contains("Shadow"));
        assertFalse(read(proxy, moderator).contains("RealAccount"));
    }

    @Test
    public void staffWhoMayNotSeeRealNamesReadTheNickABannedPlayerWoreBeforeTheKick() {
        var db = database.db();
        db.migrate();
        var proxy = new FakeProxy();
        var visibility = new PlayerVisibility(proxy.server);
        proxy.onDisconnect(player -> visibility.setNick(player, Optional.empty()));
        var moderator = proxy.join("Moderator", SystemPermissions.KICK);
        var target = proxy.join("RealAccount");
        visibility.setNick(target, Optional.of(new Nick("Shadow", "Shadow", "default")));
        var messages = Messages.load(folder.getRoot().toPath(), () -> getClass().getResourceAsStream("/messages.yml"));
        var service = new PunishmentService(proxy.server, new PunishmentRepository(db), messages, new PlayerChoices(null), visibility);

        service.ban(new Target(target.getUniqueId(), "RealAccount", Optional.of(target)), "Hacking",
                PlayerReference.named("Console"), Optional.empty());

        assertTrue(read(proxy, moderator).contains("Shadow"));
        assertFalse(read(proxy, moderator).contains("RealAccount"));
    }

    private static String read(FakeProxy proxy, Player player) {
        return proxy.received(player).stream()
                .map(message -> PlainTextComponentSerializer.plainText().serialize((Component) message))
                .collect(Collectors.joining("\n"));
    }
}
