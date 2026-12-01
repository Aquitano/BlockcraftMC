package me.blockcraft.api.game;

import me.blockcraft.api.settings.PaperLanguage;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * /forcemap: staff decide the lobby's vote while it is still open. The game names what can be forced
 * ({@code options}) and forces it, returning the name of what it forced or nothing for an unknown option. An option
 * may hold spaces, as Duell's mode followed by one of its maps does.
 */
public final class ForceMapCommand {

    private ForceMapCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(Messages gameMessages, Supplier<List<String>> options,
                                                                BooleanSupplier open,
                                                                Function<String, Optional<Component>> force) {
        return create(gameMessages, options, open, (option, messages) -> force.apply(option));
    }

    public static LiteralCommandNode<CommandSourceStack> create(Messages gameMessages, Supplier<List<String>> options,
                                                                BooleanSupplier open,
                                                                BiFunction<String, Messages, Optional<Component>> force) {
        var messages = BlockcraftApi.get().messages().prefixedLike(gameMessages);
        return Commands.literal("forcemap")
                .requires(source -> source.getSender().hasPermission(GamePermissions.FORCE_MAP))
                .then(Commands.argument("option", StringArgumentType.greedyString())
                        .suggests((context, builder) -> {
                            options.get().stream().filter(key -> key.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase()))
                                    .forEach(builder::suggest);
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            var sender = context.getSource().getSender();
                            String key = StringArgumentType.getString(context, "option").strip();
                            if (!open.getAsBoolean()) {
                                sender.sendMessage(PaperLanguage.messages(messages, sender).get("forcemap.closed"));
                                return Command.SINGLE_SUCCESS;
                            }
                            force.apply(key, PaperLanguage.messages(gameMessages, sender)).ifPresentOrElse(
                                    forced -> sender.sendMessage(PaperLanguage.messages(messages, sender).get("forcemap.done", Placeholder.component("option", forced))),
                                    () -> sender.sendMessage(PaperLanguage.messages(messages, sender).get("forcemap.unknown", Placeholder.unparsed("option", key),
                                            Placeholder.unparsed("options", String.join(", ", options.get())))));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }
}
