package me.blockcraft.system.command.player;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.moderation.PrivateChatGate;
import me.blockcraft.system.party.PartyManager;

public final class PartyChatCommand {

    private final CommandSupport support;
    private final PartyManager parties;
    private final PrivateChatGate gate;

    public PartyChatCommand(CommandSupport support, PartyManager parties, PrivateChatGate gate) {
        this.support = support;
        this.parties = parties;
        this.gate = gate;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("pc")
                .executes(support.asPlayer((player, context) -> player.sendMessage(support.messages(player).get(
                        parties.isInParty(player.getUniqueId()) ? "party.chat-usage" : "party.not-in-party"))))
                .then(BrigadierCommand.requiredArgumentBuilder("message", StringArgumentType.greedyString())
                        .executes(support.asPlayer((player, context) -> {
                            String message = StringArgumentType.getString(context, "message").trim();
                            if (message.isEmpty()) {
                                player.sendMessage(support.messages(player).get("party.chat-empty"));
                                return;
                            }
                            if (!parties.isInParty(player.getUniqueId())) {
                                player.sendMessage(support.messages(player).get("party.not-in-party"));
                                return;
                            }
                            if (!gate.allows(player, message)) {
                                return;
                            }
                            parties.chat(player, message);
                        }))));
    }
}
