package me.blockcraft.system.command.player;

import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.command.CommandSupport;

public final class PremiumCommand {

    private final CommandSupport support;

    public PremiumCommand(CommandSupport support) {
        this.support = support;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("premium")
                .executes(support.asPlayer((player, context) ->
                        support.messages(player).getLines("premium").forEach(player::sendMessage))));
    }
}
