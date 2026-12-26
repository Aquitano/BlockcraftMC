package me.blockcraft.system.command.player;

import com.mojang.brigadier.CommandDispatcher;
import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.FakeProxy;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.network.ServerDirectory;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.time.Duration;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class JoinMeCommandTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void aJoinMeSkipsPlayersWhoIgnoreTheSender() throws Exception {
        var data = folder.getRoot().toPath();
        var messages = Messages.load(data, () -> getClass().getResourceAsStream("/messages.yml"));
        var config = SystemConfig.load(data.resolve("config.yml"), () -> getClass().getResourceAsStream("/config.yml"));
        var proxy = new FakeProxy();
        var sender = proxy.join("Sender", SystemPermissions.JOIN_ME, SystemPermissions.JOIN_ME_NO_DELAY);
        var ignoring = proxy.join("Ignoring");
        var other = proxy.join("Other");
        proxy.connect(sender, "bedwars-1");
        var ignores = new IgnoreList(null);
        ignores.loaded(ignoring, Set.of(sender.getUniqueId()));
        var visibility = new PlayerVisibility(proxy.server);
        var directory = new ServerDirectory(proxy.server, "lobby", Duration.ofSeconds(15), counts -> { });
        var commands = new CommandDispatcher<CommandSource>();
        commands.getRoot().addChild(new JoinMeCommand(new CommandSupport(visibility, messages), proxy.server, visibility, ignores,
                config, directory, messages).create().getNode());

        commands.execute("joinme", sender);

        assertTrue(proxy.received(ignoring).isEmpty());
        assertFalse(proxy.received(other).isEmpty());
    }
}
