package me.blockcraft.system;

import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.Locale;
import java.util.function.Function;

/** The follow-ups staff click on a line about a player; all of them are proxy commands, so a click works on any server. */
public final class StaffButtons {

    public enum Button {
        GOTO(SystemPermissions.GOTO), WHOIS(SystemPermissions.TEAM), ALTS(SystemPermissions.ALTS);

        private final String permission;

        Button(String permission) {
            this.permission = permission;
        }
    }

    private final Function<CommandSource, Messages> messages;

    public StaffButtons(Messages messages) {
        this(source -> messages);
    }

    public StaffButtons(Function<CommandSource, Messages> messages) {
        this.messages = messages;
    }

    public Component name(CommandSource viewer, String player) {
        return Component.text(player)
                .clickEvent(ClickEvent.runCommand("/whois " + player))
                .hoverEvent(HoverEvent.showText(messages.apply(viewer).get("staff-buttons.name-hover", Placeholder.unparsed("player", player))));
    }

    /**
     * Each button is led by a space, so the result goes straight after the notice. A viewer only gets the buttons whose
     * command they may run.
     */
    public Component of(CommandSource viewer, String player, Button... buttons) {
        var messages = this.messages.apply(viewer);
        var name = Placeholder.unparsed("player", player);
        var row = Component.text();
        for (var button : buttons) {
            if (!viewer.hasPermission(button.permission)) {
                continue;
            }
            String command = button.name().toLowerCase(Locale.ROOT);
            row.append(Component.space(), messages.get("staff-buttons." + command)
                    .clickEvent(ClickEvent.runCommand("/" + command + " " + player))
                    .hoverEvent(HoverEvent.showText(messages.get("staff-buttons." + command + "-hover", name))));
        }
        return row.build();
    }
}
