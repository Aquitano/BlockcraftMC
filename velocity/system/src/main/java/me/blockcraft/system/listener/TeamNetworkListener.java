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
import java.util.function.Function;

/**
 * Answers {@code /team network}, which the team help on every Paper server links to, with the proxy commands the member
 * may run. A command is listed when it is registered here and has a line under {@code team-network.commands}.
 */
public final class TeamNetworkListener {

    public static final String DESCRIPTIONS = "team-network.commands.";
    private static final List<String> COMMAND = List.of("team", "network");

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
        commands.getAliases().stream()
                .sorted()
                .filter(name -> localized.has(DESCRIPTIONS + name) && commands.hasCommand(name, player))
                .forEach(name -> player.sendMessage(localized.get("team-network.entry",
                                Placeholder.unparsed("command", name), Placeholder.component("description", localized.get(DESCRIPTIONS + name)))
                        .clickEvent(ClickEvent.suggestCommand("/" + name + " "))
                        .hoverEvent(HoverEvent.showText(localized.get("team-network.entry-hover")))));
    }
}
