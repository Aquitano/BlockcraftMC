package me.blockcraft.system.command.player;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.moderation.DurationText;
import me.blockcraft.common.moderation.PlayerRepository;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.network.ServerDirectory;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.time.Duration;
import java.time.Instant;

/** Online players are shown as the viewer would see them; anyone else is looked up by account name only. */
public final class SeenCommand {

    private final CommandSupport support;
    private final PlayerVisibility visibility;
    private final PlayerRepository players;
    private final ServerDirectory directory;

    public SeenCommand(CommandSupport support, PlayerVisibility visibility, PlayerRepository players, ServerDirectory directory) {
        this.support = support;
        this.directory = directory;
        this.visibility = visibility;
        this.players = players;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("seen")
                .requires(CommandSupport.permission(SystemPermissions.SEEN))
                .executes(support.usage("seen.usage"))
                .then(support.playerArgument("player")
                        .executes(support.run((source, context) -> seen(source, StringArgumentType.getString(context, "player"))))));
    }

    private void seen(CommandSource source, String name) {
        var messages = support.messages(source);
        var durations = new DurationText(messages);
        var online = visibility.matches(source, name);
        if (online.size() > 1) {
            source.sendMessage(messages.get("player-ambiguous", Placeholder.unparsed("player", name)));
            return;
        }
        if (online.size() == 1) {
            source.sendMessage(messages.get("seen.online",
                    Placeholder.unparsed("player", visibility.shownName(online.getFirst())),
                    Placeholder.component("server", LobbyConnector.titleOn(directory, CommandSupport.currentServer(online.getFirst()), messages))));
            return;
        }
        players.byName(name).ifPresentOrElse(
                known -> source.sendMessage(messages.get("seen.offline",
                        Placeholder.unparsed("player", known.name()),
                        Placeholder.unparsed("time", durations.format(Duration.between(known.lastSeen(), Instant.now()))))),
                () -> source.sendMessage(messages.get("player-unknown", Placeholder.unparsed("player", name))));
    }
}
