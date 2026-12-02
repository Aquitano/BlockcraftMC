package me.blockcraft.system.command.player;

import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;

public final class DiscordCommand {

    private final CommandSupport support;

    public DiscordCommand(CommandSupport support) {
        this.support = support;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("discord")
                .requires(CommandSupport.permission(SystemPermissions.DISCORD))
                .executes(support.asPlayer((player, context) ->
                        player.sendMessage(support.messages(player).get("discord.invite")))));
    }
}
