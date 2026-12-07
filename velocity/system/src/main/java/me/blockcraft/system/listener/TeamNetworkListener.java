package me.blockcraft.system.listener;

import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.command.CommandExecuteEvent.CommandResult;
import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.SystemPermissions;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Answers {@code /team network}, which the team help on every Paper server links to, with the proxy commands the member
 * may run. A command is listed when it is registered here and has a line under {@code team-network.commands}; a
 * subcommand's line sits under its parent's name.
 */
public final class TeamNetworkListener {

    public static final String DESCRIPTIONS = "team-network.commands.";
    private static final List<String> COMMAND = List.of("team", "network");
    /** Staff children of a command every player may run, which the root aliases alone would never list. */
    private static final Map<String, String> SUBCOMMANDS = Map.of(
            "support accept", SystemPermissions.SUPPORT_STAFF,
            "support list", SystemPermissions.SUPPORT_STAFF,
            "support close", SystemPermissions.SUPPORT_STAFF,
            "report notify", SystemPermissions.REPORT_NOTIFY);

    private final CommandManager commands;
    private final Function<Player, Messages> messages;

    public TeamNetworkListener(CommandManager commands, Function<Player, Messages> messages) {
        this.commands = commands;
        this.messages = messages;
    }

    @Subscribe
    public void onCommand(CommandExecuteEvent event) {
        if (!(event.getCommandSource() instanceof Player player) || !player.hasPermission(SystemPermissions.TEAM_HELP)
                || !List.of(event.getCommand().strip().toLowerCase(Locale.ROOT).split("\\s+")).equals(COMMAND)) {
            return;
        }
        event.setResult(CommandResult.denied());
        var localized = messages.apply(player);
        localized.getLines("team-network.header").forEach(player::sendMessage);
        Stream.concat(commands.getAliases().stream().filter(name -> commands.hasCommand(name, player)),
                        SUBCOMMANDS.entrySet().stream().filter(sub -> player.hasPermission(sub.getValue())).map(Map.Entry::getKey))
                .filter(command -> localized.has(description(command)))
                .sorted()
                .forEach(command -> player.sendMessage(localized.get("team-network.entry",
                                Placeholder.unparsed("command", command), Placeholder.component("description", localized.get(description(command))))
                        .clickEvent(ClickEvent.suggestCommand("/" + command + " "))
                        .hoverEvent(HoverEvent.showText(localized.get("team-network.entry-hover")))));
    }

    private static String description(String command) {
        return DESCRIPTIONS + command.replace(' ', '.');
    }
}
