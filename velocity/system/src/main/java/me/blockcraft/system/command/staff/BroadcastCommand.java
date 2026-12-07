package me.blockcraft.system.command.staff;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.StaffActionRepository;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Sends a line to every player on the network; each one lands in {@code /stafflog}, and players wait out a cooldown between them. */
public final class BroadcastCommand {

    private static final String CONSOLE_SERVER = "proxy";

    private final CommandSupport support;
    private final ProxyServer proxy;
    private final StaffActionRepository actions;
    private final Duration cooldown;
    private final Messages messages;
    private final Logger logger;
    private final Map<UUID, Instant> lastBroadcast = new ConcurrentHashMap<>();

    public BroadcastCommand(CommandSupport support, ProxyServer proxy, StaffActionRepository actions, Duration cooldown,
                            Messages messages, Logger logger) {
        this.support = support;
        this.proxy = proxy;
        this.actions = actions;
        this.cooldown = cooldown;
        this.messages = messages;
        this.logger = logger;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("bc")
                .requires(CommandSupport.permission(SystemPermissions.BROADCAST))
                .executes(support.usage("bc.usage"))
                .then(BrigadierCommand.requiredArgumentBuilder("message", StringArgumentType.greedyString())
                        .executes(support.run((source, context) -> broadcast(source, StringArgumentType.getString(context, "message"))))));
    }

    private void broadcast(CommandSource source, String message) {
        if (source instanceof Player player && !player.hasPermission(SystemPermissions.BROADCAST_NO_COOLDOWN)) {
            var now = Instant.now();
            var last = lastBroadcast.get(player.getUniqueId());
            if (last != null && now.isBefore(last.plus(cooldown))) {
                long seconds = Math.ceilDiv(Duration.between(now, last.plus(cooldown)).toMillis(), 1000);
                player.sendMessage(support.messages(player).get("bc.cooldown", Formatter.number("seconds", seconds), Formatter.choice("unit", seconds)));
                return;
            }
            lastBroadcast.put(player.getUniqueId(), now);
        }
        var text = LegacyComponentSerializer.legacyAmpersand().deserialize(message);
        var lines = messages.getLines("bc.format", Placeholder.component("message", text));
        for (Player player : proxy.getAllPlayers()) {
            lines.forEach(player::sendMessage);
        }
        audit(source, message);
    }

    private void audit(CommandSource source, String message) {
        try {
            actions.record(CommandSupport.sender(source), "broadcast", Optional.empty(), Optional.of(message),
                    source instanceof Player player ? CommandSupport.currentServer(player) : CONSOLE_SERVER);
        } catch (DatabaseException e) {
            logger.warn("Could not log the broadcast {}", message, e);
        }
    }
}
