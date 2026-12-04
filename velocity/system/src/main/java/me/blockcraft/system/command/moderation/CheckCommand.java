package me.blockcraft.system.command.moderation;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.system.PlayerLookup;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.moderation.PunishmentService;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

public final class CheckCommand {

    private final CommandSupport support;
    private final PlayerLookup lookup;
    private final PunishmentService punishments;

    public CheckCommand(CommandSupport support, PlayerLookup lookup, PunishmentService punishments) {
        this.support = support;
        this.lookup = lookup;
        this.punishments = punishments;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("check")
                .requires(CommandSupport.permission(SystemPermissions.CHECK))
                .executes(support.usage("check.usage"))
                .then(support.playerArgument("player")
                        .executes(support.run((source, context) -> check(source, StringArgumentType.getString(context, "player"))))));
    }

    private void check(CommandSource source, String name) {
        var target = lookup.find(source, name, support.messages(source).get("player-unknown", Placeholder.unparsed("player", name)));
        if (target.isEmpty()) {
            return;
        }
        punishments.activeBan(target.get()).ifPresentOrElse(
                ban -> support.messages(source).getLines("check.banned", PunishmentService.placeholders(support.messages(source), target.get().name(), ban)).forEach(source::sendMessage),
                () -> support.messages(source).getLines("check.not-banned").forEach(source::sendMessage));
        punishments.activeMute(target.get()).ifPresentOrElse(
                mute -> support.messages(source).getLines("check.muted", PunishmentService.placeholders(support.messages(source), target.get().name(), mute)).forEach(source::sendMessage),
                () -> support.messages(source).getLines("check.not-muted").forEach(source::sendMessage));
    }
}
