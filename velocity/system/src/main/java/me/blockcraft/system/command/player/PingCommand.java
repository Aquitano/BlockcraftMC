package me.blockcraft.system.command.player;

import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;

public final class PingCommand {

    private final CommandSupport support;

    public PingCommand(CommandSupport support) {
        this.support = support;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("ping")
                .executes(support.asPlayer((player, context) ->
                        player.sendMessage(support.messages(player).pick("ping", Formatter.number("ping", player.getPing()))))));
    }
}
