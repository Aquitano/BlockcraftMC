package me.blockcraft.system;

import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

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

    /**
     * A notice from a Paper server carries the same buttons for every viewer. This drops each button that runs or suggests a
     * command the viewer is refused, together with the space that leads it. A refused click on the notice itself only
     * loses its click and hover, so the notice still arrives.
     */
    public static Component withoutRefused(Component notice, Predicate<String> refused) {
        var pruned = pruned(notice, refused);
        return isRefusedButton(notice, refused) ? pruned.clickEvent(null).hoverEvent(null) : pruned;
    }

    private static Component pruned(Component component, Predicate<String> refused) {
        var kept = new ArrayList<Component>();
        for (var child : component.children()) {
            if (isRefusedButton(child, refused)) {
                if (!kept.isEmpty() && isBareSpace(kept.getLast())) {
                    kept.removeLast();
                }
                continue;
            }
            var pruned = pruned(child, refused);
            if (child.children().isEmpty() || !isBareSpace(pruned)) {
                kept.add(pruned);
            }
        }
        var withKept = component.children(kept);
        if (!(withKept instanceof TranslatableComponent translatable)) {
            return withKept;
        }
        return translatable.arguments(translatable.arguments().stream()
                .map(argument -> argument.value() instanceof Component value
                        ? TranslationArgument.component(isRefusedButton(value, refused) ? Component.empty() : pruned(value, refused))
                        : argument)
                .toList());
    }

    private static boolean isRefusedButton(Component component, Predicate<String> refused) {
        var click = component.clickEvent();
        if (click == null || !(click.payload() instanceof ClickEvent.Payload.Text text) || !text.value().startsWith("/")
                || (click.action() != ClickEvent.Action.RUN_COMMAND && click.action() != ClickEvent.Action.SUGGEST_COMMAND)) {
            return false;
        }
        return refused.test(text.value().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT));
    }

    private static boolean isBareSpace(Component component) {
        return component.equals(Component.space());
    }
}
