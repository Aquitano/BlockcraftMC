package me.blockcraft.system.command.staff;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.DurationText;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.common.network.ServerRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.Locale;

public final class ServersCommand {

    private final CommandSupport support;
    private final ServerRepository servers;
    private final SystemConfig config;

    public ServersCommand(CommandSupport support, ServerRepository servers, SystemConfig config) {
        this.support = support;
        this.servers = servers;
        this.config = config;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("servers")
                .requires(CommandSupport.permission(SystemPermissions.TEAM))
                .executes(support.run((source, context) -> list(source))));
    }

    private void list(CommandSource source) {
        var entries = servers.all();
        var messages = support.messages(source);
        if (entries.isEmpty()) {
            source.sendMessage(messages.get("servers.empty"));
            return;
        }
        source.sendMessage(messages.get("servers.header", Formatter.number("count", entries.size())));
        for (var entry : entries) {
            source.sendMessage(entry(source, entry));
        }
    }

    Component entry(CommandSource source, ServerRepository.Entry entry) {
        var language = support.language(source);
        var messages = support.messages(language);
        var locale = language.locale();
        boolean stale = entry.heartbeatAge().toSeconds() >= config.discovery().staleSeconds();
        var status = entry.server().status();
        var key = entry.server().quiet() ? "servers.entry-quiet" : stale ? "servers.entry-stale" : "servers.entry";
        return messages.get(key,
                Placeholder.unparsed("server", entry.server().name()),
                Placeholder.unparsed("group", entry.server().group()),
                Placeholder.unparsed("state", status.state().name()),
                Formatter.number("online", status.online()),
                Formatter.number("max", status.maxPlayers()),
                Placeholder.component("tps", tps(messages, locale, status.tps())),
                Placeholder.component("mspt", mspt(messages, locale, status.mspt())),
                Placeholder.unparsed("age", new DurationText(messages).format(entry.heartbeatAge())));
    }

    private Component tps(Messages messages, Locale locale, double tps) {
        var health = config.serverHealth();
        return health(messages, locale, tps < health.tpsCritical() ? "critical" : tps < health.tpsWarn() ? "warn" : "good", tps);
    }

    private Component mspt(Messages messages, Locale locale, double mspt) {
        var health = config.serverHealth();
        return health(messages, locale, mspt >= health.msptCritical() ? "critical" : mspt >= health.msptWarn() ? "warn" : "good", mspt);
    }

    private static Component health(Messages messages, Locale locale, String level, double value) {
        return messages.get("servers.health." + level, Placeholder.unparsed("value", String.format(locale, "%.1f", value)));
    }
}
