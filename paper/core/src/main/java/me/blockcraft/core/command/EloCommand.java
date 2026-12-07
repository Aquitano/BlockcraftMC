package me.blockcraft.core.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.elo.Elo;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.elo.EloEntry;
import me.blockcraft.common.elo.EloRating;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;

public final class EloCommand {

    private static final int TOP_SIZE = 10;

    private EloCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(Plugin plugin, Elo elo, Messages messages) {
        return Commands.literal("elo")
                .requires(source -> source.getSender() instanceof Player)
                .executes(context -> {
                    var player = context.getSource().getPlayerOrThrow();
                    var uuid = player.getUniqueId();
                    Tasks.async(plugin, () -> elo.rating(uuid),
                            rating -> player.sendMessage(PaperLanguage.messages(messages, player).get("elo.self", describe(elo, rating, player))), () -> failed(player));
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("top")
                        .executes(context -> {
                            var player = context.getSource().getPlayerOrThrow();
                            Tasks.async(plugin, () -> elo.top(TOP_SIZE), entries -> sendTop(player, elo, messages, entries), () -> failed(player));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            if (context.getSource().getSender() instanceof Player viewer) {
                                Bukkit.getOnlinePlayers().stream()
                                        .filter(viewer::canSee)
                                        .map(Player::getName)
                                        .filter(name -> name.toLowerCase().startsWith(builder.getRemainingLowerCase()))
                                        .forEach(builder::suggest);
                            }
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            var player = context.getSource().getPlayerOrThrow();
                            String name = StringArgumentType.getString(context, "player");
                            var target = Placeholder.unparsed("player", name);
                            Tasks.async(plugin, () -> elo.ratingByName(name), rating -> {
                                var localized = PaperLanguage.messages(messages, player);
                                player.sendMessage(rating.map(found -> localized.get("elo.other", describe(elo, found, player), target))
                                        .orElseGet(() -> localized.get("elo.unknown", target)));
                            }, () -> failed(player));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    private static void failed(Player player) {
        player.sendMessage(PaperLanguage.messages(BlockcraftApi.get().messages(), player).get("operation.failed"));
    }

    private static TagResolver describe(Elo elo, EloRating rating, Player player) {
        return TagResolver.resolver(elo.placeholders(rating, PaperLanguage.of(player)),
                Formatter.number("wins", rating.wins()),
                Formatter.number("losses", rating.losses()),
                Formatter.choice("wins-unit", rating.wins()),
                Formatter.choice("losses-unit", rating.losses()),
                Placeholder.unparsed("season", elo.season().key()));
    }

    private static void sendTop(Player player, Elo elo, Messages catalog, List<EloEntry> entries) {
        var language = PaperLanguage.of(player);
        var messages = catalog.forLanguage(language);
        player.sendMessage(messages.get("elo.top.separator"));
        player.sendMessage(messages.get("elo.top.title", Placeholder.unparsed("season", elo.season().key())));
        if (entries.isEmpty()) {
            player.sendMessage(messages.get("elo.top.empty"));
        }
        int rank = 0;
        for (var entry : entries) {
            rank++;
            player.sendMessage(messages.get(rank == 1 ? "elo.top.first" : "elo.top.entry",
                    Formatter.number("rank", rank),
                    Placeholder.unparsed("name", entry.name()),
                    Formatter.number("rating", entry.rating()),
                    Placeholder.component("group", elo.groupName(entry.rating(), language))));
        }
        player.sendMessage(messages.get("elo.top.separator"));
    }
}
