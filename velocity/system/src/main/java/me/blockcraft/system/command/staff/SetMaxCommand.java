package me.blockcraft.system.command.staff;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;

public final class SetMaxCommand {

    private final CommandSupport support;
    private final SystemConfig config;

    public SetMaxCommand(CommandSupport support, SystemConfig config) {
        this.support = support;
        this.config = config;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("setmax")
                .requires(CommandSupport.permission(SystemPermissions.SET_MAX))
                .executes(support.run((source, context) ->
                        source.sendMessage(support.messages(source).get("setmax.current", Formatter.number("max", config.maxPlayers())))))
                .then(BrigadierCommand.requiredArgumentBuilder("max", IntegerArgumentType.integer(0))
                        .executes(support.run((source, context) -> {
                            int max = IntegerArgumentType.getInteger(context, "max");
                            config.setMaxPlayers(max);
                            source.sendMessage(support.messages(source).get("setmax.done", Formatter.number("max", max)));
                        }))));
    }
}
