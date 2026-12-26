package me.blockcraft.core.command;

import me.blockcraft.api.settings.PaperLanguage;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.audit.StaffAudit;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.Set;

public final class SudoCommand {

    private SudoCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(StaffAudit audit, Messages messages, Set<String> protectedNames) {
        return Commands.literal("sudo")
                .requires(CorePermission.of("sudo"))
                .executes(context -> {
                    context.getSource().getSender().sendMessage(PaperLanguage.messages(messages, context.getSource().getSender()).get("sudo.usage"));
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("player", ArgumentTypes.player())
                        .executes(context -> {
                            context.getSource().getSender().sendMessage(PaperLanguage.messages(messages, context.getSource().getSender()).get("sudo.usage"));
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(context -> {
                                    var sender = context.getSource().getSender();
                                    var target = Players.resolve(context, "player");
                                    if (!TargetGuard.notSelf(sender, target, messages) || !TargetGuard.mayTarget(sender, target, messages)) {
                                        return Command.SINGLE_SUCCESS;
                                    }
                                    if (target.isOp() || protectedNames.contains(BlockcraftApi.get().realName(target).toLowerCase())) {
                                        sender.sendMessage(PaperLanguage.messages(messages, sender).get("sudo.protected"));
                                        return Command.SINGLE_SUCCESS;
                                    }
                                    String message = StringArgumentType.getString(context, "message");
                                    sender.sendMessage(PaperLanguage.messages(messages, sender).get("sudo.done",
                                            Placeholder.unparsed("player", target.getName()),
                                            Placeholder.unparsed("message", message)));
                                    audit.record(sender, "sudo", target, message);
                                    target.chat(message);
                                    return Command.SINGLE_SUCCESS;
                                })))
                .build();
    }
}
