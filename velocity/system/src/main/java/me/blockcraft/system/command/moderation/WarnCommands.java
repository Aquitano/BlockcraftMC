package me.blockcraft.system.command.moderation;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.db.UncertainCommitException;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.Warn;
import me.blockcraft.common.moderation.WarnRepository;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.system.PlayerLookup;
import me.blockcraft.system.PlayerLookup.Target;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * {@code /warn} warns an online player, or an offline one after confirming with the trailing "*" the click action
 * appends; {@code /warns} counts, lists and clears them.
 */
public final class WarnCommands {

    private static final String FORCE_SUFFIX = "*";
    private static final int MAX_LISTED = 18;
    private static final String EVERY_PLAYER = "";
    private static final Duration CONFIRM_TTL = Duration.ofSeconds(30);

    private record PendingClear(String players, Instant askedAt) {
    }

    private record ForcedWarn(PlayerReference issuer, UUID target, Optional<String> reason) {
    }

    private final CommandSupport support;
    private final ProxyServer proxy;
    private final PlayerLookup lookup;
    private final PlayerVisibility visibility;
    private final WarnRepository warns;
    private final SystemConfig config;
    private final Messages messages;
    private final StrafeOffers strafeOffers;
    /** When each offline warn was last confirmed; a repeat within {@link #CONFIRM_TTL} is a double click or a retry. */
    private final Map<ForcedWarn, Instant> forcedWarns = new ConcurrentHashMap<>();
    private final Map<PlayerReference, PendingClear> pendingClears = new ConcurrentHashMap<>();

    public WarnCommands(CommandSupport support, ProxyServer proxy, PlayerLookup lookup, PlayerVisibility visibility,
                        WarnRepository warns, SystemConfig config, Messages messages, StrafeOffers strafeOffers) {
        this.support = support;
        this.proxy = proxy;
        this.lookup = lookup;
        this.visibility = visibility;
        this.warns = warns;
        this.config = config;
        this.messages = messages;
        this.strafeOffers = strafeOffers;
    }

    public List<BrigadierCommand> create() {
        return List.of(warn(), warns());
    }

    /** "{@code <player>[*] [reason]}" is one greedy argument because Brigadier words cannot carry the "*". */
    private BrigadierCommand warn() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("warn")
                .requires(CommandSupport.permission(SystemPermissions.WARN))
                .executes(support.usage("warn.usage"))
                .then(BrigadierCommand.requiredArgumentBuilder("args", StringArgumentType.greedyString())
                        .suggests((context, builder) -> builder.getRemaining().contains(" ")
                                ? builder.buildFuture()
                                : support.suggestPlayers(context.getSource(), builder))
                        .executes(support.run((source, context) -> {
                            String[] parts = StringArgumentType.getString(context, "args").trim().split("\\s+", 2);
                            warn(source, parts[0], parts.length > 1 ? Optional.of(parts[1]) : Optional.empty());
                        }))));
    }

    private BrigadierCommand warns() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("warns")
                .requires(CommandSupport.permission(SystemPermissions.WARNS))
                .executes(support.usage("warns.usage"))
                .then(confirmClear("clear"))
                .then(confirmClear("reset"))
                .then(BrigadierCommand.literalArgumentBuilder("clear*")
                        .executes(support.run((source, context) -> clearAll(source)))
                        .then(support.playerArgument("player")
                                .executes(support.run((source, context) -> clear(source, StringArgumentType.getString(context, "player"))))))
                .then(BrigadierCommand.literalArgumentBuilder("get")
                        .executes(support.usage("warns.usage"))
                        .then(support.playerArgument("player")
                                .executes(support.run((source, context) -> get(source, StringArgumentType.getString(context, "player"))))))
                .then(BrigadierCommand.literalArgumentBuilder("list")
                        .executes(support.run((source, context) -> list(source)))));
    }

    private void warn(CommandSource source, String argument, Optional<String> reason) {
        boolean forced = argument.endsWith(FORCE_SUFFIX);
        String name = forced ? argument.substring(0, argument.length() - FORCE_SUFFIX.length()) : argument;
        var target = lookup.find(source, name, support.messages(source).get("player-unknown", Placeholder.unparsed("player", name)));
        if (target.isEmpty()) {
            return;
        }
        if (!support.mayModerate(source, target.get().uuid())) {
            return;
        }
        if (target.get().online().isPresent()) {
            if (target.get().online().get().hasPermission(SystemPermissions.WARN)) {
                source.sendMessage(support.messages(source).get("warn.protected"));
                return;
            }
            apply(source, target.get(), reason, () -> { });
            return;
        }
        var issuer = CommandSupport.sender(source);
        if (!forced) {
            source.sendMessage(support.messages(source).get("warn.offline"));
            var placeholders = Placeholder.unparsed("player", target.get().name());
            source.sendMessage(support.messages(source).get("warn.offline-click", placeholders)
                    .clickEvent(ClickEvent.runCommand("/warn " + target.get().name() + FORCE_SUFFIX + reason.map(text -> " " + text).orElse("")))
                    .hoverEvent(HoverEvent.showText(messages.get("warn.offline-hover", placeholders))));
            return;
        }
        var attempt = new ForcedWarn(issuer, target.get().uuid(), reason);
        Instant now = Instant.now();
        forcedWarns.values().removeIf(at -> !recent(at, now));
        if (forcedWarns.compute(attempt, (key, earlier) -> earlier != null && recent(earlier, now) ? earlier : now) != now) {
            return;
        }
        apply(source, target.get(), reason, () -> forcedWarns.remove(attempt, now));
    }

    private static boolean recent(Instant at, Instant now) {
        return Duration.between(at, now).compareTo(CONFIRM_TTL) <= 0;
    }

    /**
     * {@code unstored} runs only when the warn was certainly not stored. A failed commit may have stored it, and a
     * failure in the feedback after the write leaves it stored.
     */
    private void apply(CommandSource source, Target target, Optional<String> reason, Runnable unstored) {
        String publicName = target.online().map(visibility::shownName).orElse(target.name());
        int count;
        try {
            count = warns.add(target.uuid(), reason, CommandSupport.sender(source));
        } catch (UncertainCommitException failure) {
            source.sendMessage(support.messages(source).get("warn.uncertain",
                    Placeholder.unparsed("player", nameFor(source, target, publicName))));
            throw failure;
        } catch (RuntimeException failure) {
            unstored.run();
            throw failure;
        }
        Function<Audience, TagResolver> placeholders = viewer -> TagResolver.resolver(
                Placeholder.unparsed("player", nameFor(viewer, target, publicName)),
                Formatter.number("count", count),
                Formatter.number("max", config.maxWarns()),
                Placeholder.unparsed("reason", reason.orElse("")));
        support.broadcast(proxy, (viewer, catalog) ->
                catalog.get(reason.isPresent() ? "warn.broadcast-reason" : "warn.broadcast", placeholders.apply(viewer)));
        boolean limitReached = count >= config.maxWarns();
        target.online().ifPresent(player -> {
            player.sendMessage(support.messages(player).get("warn.you-have", placeholders.apply(player)));
            if (limitReached) {
                player.disconnect(support.messages(player).getJoined("warn.kick-screen", placeholders.apply(player)));
            }
        });
        if (limitReached) {
            var issuerPlaceholders = placeholders.apply(source);
            String offer = strafeOffers.offer(CommandSupport.sender(source), nameFor(source, target, publicName), target.uuid());
            support.messages(source).getLines("warn.ban-hint", issuerPlaceholders).forEach(source::sendMessage);
            source.sendMessage(support.messages(source).get("warn.ban-click", issuerPlaceholders)
                    .clickEvent(ClickEvent.runCommand("/strafe " + offer))
                    .hoverEvent(HoverEvent.showText(messages.get("warn.ban-hover", issuerPlaceholders))));
        }
    }

    /** Players read the nick, so a warn never unmasks it; the console and staff who see real names read the account. */
    private String nameFor(Audience viewer, Target target, String publicName) {
        return viewer instanceof CommandSource source && visibility.seesRealNames(source) ? target.name() : publicName;
    }

    private LiteralArgumentBuilder<CommandSource> confirmClear(String literal) {
        return BrigadierCommand.literalArgumentBuilder(literal)
                .executes(support.run((source, context) -> askClearAll(source)))
                .then(support.playerArgument("player")
                        .executes(support.run((source, context) -> askClear(source, StringArgumentType.getString(context, "player")))));
    }

    private void askClearAll(CommandSource source) {
        pendingClears.put(CommandSupport.sender(source), new PendingClear(EVERY_PLAYER, Instant.now()));
        source.sendMessage(support.messages(source).get("warns.clear-all-confirm")
                .clickEvent(ClickEvent.runCommand("/warns clear*"))
                .hoverEvent(HoverEvent.showText(messages.get("warns.clear-hover"))));
    }

    private void askClear(CommandSource source, String player) {
        pendingClears.put(CommandSupport.sender(source), new PendingClear(player.toLowerCase(), Instant.now()));
        source.sendMessage(support.messages(source).get("warns.clear-confirm", Placeholder.unparsed("player", player))
                .clickEvent(ClickEvent.runCommand("/warns clear* " + player))
                .hoverEvent(HoverEvent.showText(messages.get("warns.clear-hover"))));
    }

    /** {@code clear*} only follows a recent {@code clear} of the same players, so typing it straight away asks first. */
    private boolean confirmed(CommandSource source, String cleared) {
        var pending = pendingClears.remove(CommandSupport.sender(source));
        return pending != null && pending.players().equals(cleared)
                && Duration.between(pending.askedAt(), Instant.now()).compareTo(CONFIRM_TTL) <= 0;
    }

    private void clearAll(CommandSource source) {
        if (!confirmed(source, EVERY_PLAYER)) {
            askClearAll(source);
            return;
        }
        warns.clearAll();
        source.sendMessage(support.messages(source).get("warns.cleared-all"));
    }

    private void clear(CommandSource source, String name) {
        if (!confirmed(source, name.toLowerCase())) {
            askClear(source, name);
            return;
        }
        lookup.find(source, name, support.messages(source).get("player-unknown", Placeholder.unparsed("player", name))).ifPresent(target -> {
            int removed = warns.clear(target.uuid());
            source.sendMessage(support.messages(source).get("warns.cleared", Placeholder.unparsed("player", target.name()), Formatter.number("count", removed)));
        });
    }

    private void get(CommandSource source, String name) {
        lookup.find(source, name, support.messages(source).get("player-unknown", Placeholder.unparsed("player", name))).ifPresent(target -> {
            var list = warns.list(target.uuid());
            source.sendMessage(support.messages(source).get("warns.get", Placeholder.unparsed("player", target.name()), Formatter.number("count", list.size())));
            for (int i = 0; i < list.size(); i++) {
                source.sendMessage(entry(i + 1, list.get(i)));
            }
        });
    }

    private Component entry(int number, Warn warn) {
        return messages.get("warns.entry",
                Formatter.number("number", number),
                Placeholder.component("reason", warn.reason().<Component>map(Component::text).orElseGet(() -> messages.get("warns.no-reason"))),
                Placeholder.component("issuer", warn.issuer().<Component>map(issuer -> Component.text(issuer.name()))
                        .orElseGet(() -> messages.get("warns.unknown-issuer"))));
    }

    private void list(CommandSource source) {
        var counts = warns.counts();
        source.sendMessage(support.messages(source).get("warns.list-header", Formatter.number("count", counts.size())));
        for (var entry : counts.subList(0, Math.min(counts.size(), MAX_LISTED))) {
            source.sendMessage(support.messages(source).get("warns.list-entry",
                    Placeholder.unparsed("player", entry.name()), Formatter.number("count", entry.count())));
        }
        if (counts.size() > MAX_LISTED) {
            source.sendMessage(support.messages(source).get("warns.most", Formatter.number("shown", MAX_LISTED)));
        }
    }
}
