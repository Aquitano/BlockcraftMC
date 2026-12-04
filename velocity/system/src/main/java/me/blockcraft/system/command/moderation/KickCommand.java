package me.blockcraft.system.command.moderation;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.system.PlayerLookup;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

public final class KickCommand {

    private final CommandSupport support;
    private final ProxyServer proxy;
    private final PlayerLookup lookup;

    public KickCommand(CommandSupport support, ProxyServer proxy, PlayerLookup lookup) {
        this.support = support;
        this.proxy = proxy;
        this.lookup = lookup;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("kick")
                .requires(CommandSupport.permission(SystemPermissions.KICK))
                .executes(support.usage("kick.usage"))
                .then(support.playerArgument("player")
                        .executes(support.usage("kick.usage"))
                        .then(BrigadierCommand.requiredArgumentBuilder("reason", StringArgumentType.greedyString())
                                .executes(support.run((source, context) -> kick(source,
                                        StringArgumentType.getString(context, "player"),
                                        StringArgumentType.getString(context, "reason")))))));
    }

    private void kick(CommandSource source, String name, String reason) {
        var target = lookup.online(source, name, support.messages(source).get("kick.offline"));
        if (target.isEmpty()) {
            return;
        }
        if (!support.mayModerate(source, target.get().getUniqueId())) {
            return;
        }
        source.sendMessage(support.messages(source).get("kick.done"));
        var placeholders = TagResolver.resolver(
                Placeholder.unparsed("player", target.get().getUsername()),
                Placeholder.unparsed("issuer", CommandSupport.sender(source).name()),
                Placeholder.unparsed("reason", reason));
        for (Player staff : proxy.getAllPlayers()) {
            if (staff.hasPermission(SystemPermissions.KICK)) {
                support.messages(staff).getLines("kick.notify", placeholders).forEach(staff::sendMessage);
            }
        }
        target.get().disconnect(support.messages(target.get()).getJoined("kick.screen", placeholders));
    }
}
