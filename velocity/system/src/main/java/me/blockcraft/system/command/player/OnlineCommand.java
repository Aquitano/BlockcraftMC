package me.blockcraft.system.command.player;

import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;

public final class OnlineCommand {

    private final CommandSupport support;
    private final PlayerVisibility visibility;

    public OnlineCommand(CommandSupport support, PlayerVisibility visibility) {
        this.support = support;
        this.visibility = visibility;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("online")
                .executes(support.asPlayer((player, context) -> {
                    int count = visibility.countFor(player);
                    player.sendMessage(support.messages(player).get("online", Formatter.number("count", count), Formatter.choice("unit", count)));
                })));
    }
}
