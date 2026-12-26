package me.blockcraft.system.command.staff;

import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerRepository;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Proxy;
import java.time.Duration;

import static org.junit.Assert.assertTrue;

public final class ServersCommandTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theHeartbeatAgeAndHealthUseTheStaffLanguageWithAGermanConsoleDefault() {
        var data = folder.getRoot().toPath();
        var messages = Messages.load(data, () -> getClass().getResourceAsStream("/messages.yml"),
                () -> getClass().getResourceAsStream("/messages.en.yml"));
        var config = SystemConfig.load(data.resolve("config.yml"), () -> getClass().getResourceAsStream("/config.yml"));
        var proxy = new FakeProxy();
        var english = proxy.join("Staff");
        var console = (CommandSource) Proxy.newProxyInstance(CommandSource.class.getClassLoader(),
                new Class<?>[]{CommandSource.class}, (source, method, args) -> { throw new AssertionError(method); });
        var support = new CommandSupport(null, messages, player -> Language.ENGLISH);
        var command = new ServersCommand(support, null, config);
        var server = new ServerRecord(new ServerIdentity("lobby-1", "lobby", "localhost", 25565),
                new ServerStatus(ServerState.LOBBY, 1, 50, 19.5, 23.5), 1);
        var entry = new ServerRepository.Entry(server, Duration.ofSeconds(5));
        var plain = PlainTextComponentSerializer.plainText();
        var englishLine = plain.serialize(command.entry(english, entry));
        var germanLine = plain.serialize(command.entry(console, entry));

        assertTrue(englishLine, englishLine.contains("5 seconds") && englishLine.contains("19.5") && englishLine.contains("23.5"));
        assertTrue(germanLine, germanLine.contains("5 Sekunden") && germanLine.contains("19,5") && germanLine.contains("23,5"));
    }
}
