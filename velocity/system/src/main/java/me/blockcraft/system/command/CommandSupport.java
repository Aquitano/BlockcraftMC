package me.blockcraft.system.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.chat.ChatColourCodes;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.rank.ProxyRanks;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Shared Brigadier glue: permission predicates, player-only executors, online-name suggestions. */
public final class CommandSupport {

    @FunctionalInterface
    public interface PlayerAction {
        void run(Player player, CommandContext<CommandSource> context);
    }

    @FunctionalInterface
    public interface SourceAction {
        void run(CommandSource source, CommandContext<CommandSource> context);
    }

    private final PlayerVisibility visibility;
    private final Messages messages;
    private final Function<Player, Language> language;

    public CommandSupport(PlayerVisibility visibility, Messages messages) {
        this(visibility, messages, player -> Language.GERMAN);
    }

    public CommandSupport(PlayerVisibility visibility, Messages messages, Function<Player, Language> language) {
        this.visibility = visibility;
        this.messages = messages;
        this.language = language;
    }

    public Language language(CommandSource source) {
        return source instanceof Player player ? language.apply(player) : Language.GERMAN;
    }

    public Messages messages(CommandSource source) {
        return messages.hasEnglish() ? messages(language(source)) : messages;
    }

    public Messages messages(Language language) {
        return messages.forLanguage(language);
    }

    public void broadcast(ProxyServer proxy, Function<Messages, Component> render) {
        broadcast(proxy, (viewer, catalog) -> render.apply(catalog));
    }

    public void broadcast(ProxyServer proxy, BiFunction<Audience, Messages, Component> render) {
        proxy.forEachAudience(audience -> {
            if (audience == proxy) {
                proxy.getAllPlayers().forEach(player -> player.sendMessage(render.apply(player, messages(player))));
            } else {
                audience.sendMessage(render.apply(audience, audience instanceof CommandSource source ? messages(source) : messages));
            }
        });
    }

    public static Predicate<CommandSource> permission(String node) {
        return source -> source.hasPermission(node);
    }

    public Command<CommandSource> usage(String key) {
        return context -> {
            context.getSource().sendMessage(messages(context.getSource()).get(key));
            return Command.SINGLE_SUCCESS;
        };
    }

    public Command<CommandSource> run(SourceAction action) {
        return context -> {
            action.run(context.getSource(), context);
            return Command.SINGLE_SUCCESS;
        };
    }

    public Command<CommandSource> asPlayer(PlayerAction action) {
        return context -> {
            if (context.getSource() instanceof Player player) {
                action.run(player, context);
            } else {
                context.getSource().sendMessage(messages.get("player-only"));
            }
            return Command.SINGLE_SUCCESS;
        };
    }

    /** Staff may not punish themselves, nor anyone the rank ladder does not put below them; the console always may. */
    public boolean mayModerate(CommandSource source, UUID target) {
        if (!(source instanceof Player actor)) {
            return true;
        }
        if (actor.getUniqueId().equals(target)) {
            source.sendMessage(messages(source).get("moderation.self"));
            return false;
        }
        if (actor.hasPermission(SystemPermissions.BYPASS_RANK) || ProxyRanks.outranks(actor, target)) {
            return true;
        }
        source.sendMessage(messages(source).get("moderation.protected"));
        return false;
    }

    /** Lifting or replacing what someone handed out also needs them not to outrank the source; the console always may. */
    public boolean mayOverrule(CommandSource source, PlayerReference issuer) {
        if (!(source instanceof Player actor) || actor.hasPermission(SystemPermissions.BYPASS_RANK)
                || issuer.uuid().filter(id -> ProxyRanks.ranksAbove(id, actor)).isEmpty()) {
            return true;
        }
        source.sendMessage(messages(source).get("moderation.issuer-outranks"));
        return false;
    }

    public RequiredArgumentBuilder<CommandSource, String> playerArgument(String name) {
        return BrigadierCommand.requiredArgumentBuilder(name, StringArgumentType.word())
                .suggests((context, builder) -> suggestPlayers(context.getSource(), builder));
    }

    /** Completes the names the source would see in the tab list. */
    public CompletableFuture<Suggestions> suggestPlayers(CommandSource source, SuggestionsBuilder builder) {
        String typed = builder.getRemaining().toLowerCase();
        visibility.namesFor(source).filter(shown -> shown.toLowerCase().startsWith(typed)).forEach(builder::suggest);
        return builder.buildFuture();
    }

    /** Brigadier words also allow characters no Minecraft name has. */
    public void withReference(CommandSource source, String name, Consumer<PlayerReference> action) {
        if (PlayerReference.isName(name)) {
            action.accept(PlayerReference.named(name));
        } else {
            source.sendMessage(messages(source).get("player-unknown", Placeholder.unparsed("player", name)));
        }
    }

    /** Who acts: the player's account, or the console by name alone. */
    public static PlayerReference sender(CommandSource source) {
        return source instanceof Player player ? PlayerReference.known(player.getUniqueId(), player.getUsername()) : PlayerReference.named("Console");
    }

    /** What a player typed, with legacy {@code &} codes only for those whose public chat is coloured too. */
    public static Component typedText(Player sender, PlayerVisibility visibility, String text) {
        return rendersColourCodes(sender, visibility) ? ChatColourCodes.render(text) : Component.text(text);
    }

    /** As on Paper: a worn nick turns the colours off, so they cannot give the wearer away. */
    public static boolean rendersColourCodes(Player sender, PlayerVisibility visibility) {
        return sender.hasPermission(SystemPermissions.CHAT_COLOR) && visibility.nick(sender).isEmpty();
    }

    public boolean rendersColourCodes(Player sender) {
        return rendersColourCodes(sender, visibility);
    }

    public static String currentServer(Player player) {
        return player.getCurrentServer().map(connection -> connection.getServerInfo().getName()).orElse("");
    }
}
