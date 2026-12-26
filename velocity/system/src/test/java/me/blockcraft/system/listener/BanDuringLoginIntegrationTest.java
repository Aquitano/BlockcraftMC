package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.moderation.PunishmentService;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.helpers.NOPLogger;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BanDuringLoginIntegrationTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void aBanStoredBeforeRegistrationKeepsThePlayerOffTheFirstServer() throws IOException {
        var db = database.db();
        db.migrate();
        var proxy = new FakeProxy();
        var banned = proxy.join("Banned");
        var bystander = proxy.join("Bystander");
        var data = folder.newFolder().toPath();
        var config = SystemConfig.load(data.resolve("config.yml"), () -> getClass().getResourceAsStream("/config.yml"));
        var messages = Messages.load(data, () -> getClass().getResourceAsStream("/messages.yml"));
        var punishments = new PunishmentRepository(db);
        var listener = new LoginListener(this, proxy.server, config, null, null, null,
                new PunishmentService(proxy.server, punishments, messages, new PlayerChoices(null),
                        new PlayerVisibility(proxy.server)), null, null, null, null,
                messages, NOPLogger.NOP_LOGGER, null, null, null);
        punishments.ban(banned.getUniqueId(), "Hacking", new PlayerReference("Staff", Optional.empty()), Optional.empty());

        for (var player : List.of(banned, bystander)) {
            listener.onRegistered(new PostLoginEvent(player)).execute(new Continuation() {
                @Override
                public void resume() {
                }

                @Override
                public void resumeWithException(Throwable exception) {
                    throw new AssertionError(exception);
                }
            });
        }

        assertFalse(banned.isActive());
        assertEquals(1, proxy.received(banned).size());
        assertTrue(bystander.isActive());
    }
}
