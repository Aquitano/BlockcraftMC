package me.blockcraft.zombies;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.zombies.config.ZombiesConfig;
import me.blockcraft.zombies.game.Boon;
import me.blockcraft.zombies.game.DebugControls;
import me.blockcraft.zombies.game.Difficulty;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.WaveEvent;
import me.blockcraft.zombies.game.ZombiesGame;
import me.blockcraft.zombies.game.boss.BossSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * {@code /zdebug}, for staff who test a feature without playing up to it. Each use goes to the console, and a round in
 * which one changed anything says so in its round line. The README's Debugging section lists the subcommands.
 */
final class DebugCommand {

    private static final String PERMISSION = "blockcraft.zombies.debug";
    private static final int MAX_COUNT = 50;

    private final RoundHost<ZombiesGame> host;
    private final ZombiesConfig config;
    private final Logger log;
    private final Supplier<Map<EnemyKind, BossSpec>> bosses;

    /** {@code bosses} reads the {@code bosses} section of config.yml afresh, throwing on a broken file or section. */
    DebugCommand(RoundHost<ZombiesGame> host, ZombiesConfig config, Logger log, Supplier<Map<EnemyKind, BossSpec>> bosses) {
        this.host = host;
        this.config = config;
        this.log = log;
        this.bosses = bosses;
    }

    LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("zdebug")
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .executes(context -> anyone(context, DebugControls::info))
                .then(Commands.literal("info").executes(context -> anyone(context, DebugControls::info)))
                .then(Commands.literal("wave")
                        .then(Commands.literal("skip").executes(context -> anyone(context, DebugControls::skipWave)))
                        .then(Commands.argument("wave", IntegerArgumentType.integer(1, config.waves().total())).executes(context ->
                                anyone(context, debug -> debug.wave(IntegerArgumentType.getInteger(context, "wave"))))))
                .then(boss())
                .then(quest())
                .then(Commands.literal("power").executes(context -> anyone(context, DebugControls::power)))
                .then(Commands.literal("doors").executes(context -> anyone(context, DebugControls::doors)))
                .then(Commands.literal("gold").then(Commands.argument("amount", IntegerArgumentType.integer(1, 1_000_000))
                        .executes(context -> player(context, (debug, player) -> debug.gold(player, IntegerArgumentType.getInteger(context, "amount"))))))
                .then(Commands.literal("god").executes(context -> player(context, DebugControls::god)))
                .then(Commands.literal("heal").executes(context -> player(context, DebugControls::heal)))
                .then(choices("powerup", ZombiesGame.Powerup.values(), ZombiesGame.Powerup::key,
                        powerup -> context -> player(context, (debug, player) -> debug.powerup(player, powerup))))
                .then(Commands.literal("grenades").then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_COUNT))
                        .executes(context -> player(context, (debug, player) -> debug.grenades(player, IntegerArgumentType.getInteger(context, "count"))))))
                .then(choices("boon", Boon.values(), Boon::key, boon -> context -> player(context, (debug, player) -> debug.boon(player, boon))))
                .then(Commands.literal("boons").executes(context -> player(context, DebugControls::boons)))
                .then(choices("event", WaveEvent.Kind.values(), WaveEvent.Kind::key, kind -> context -> anyone(context, debug -> debug.event(kind))))
                .then(choices("situation", config.situations().keySet().toArray(String[]::new), Function.identity(),
                        key -> context -> anyone(context, debug -> debug.situation(key))))
                .then(choices("difficulty", Difficulty.values(), Difficulty::key, difficulty -> context -> anyone(context, debug -> debug.difficulty(difficulty))))
                .then(spawn())
                .build();
    }

    private LiteralArgumentBuilder<CommandSourceStack> boss() {
        var boss = choices("boss", config.bosses().keySet().stream().sorted().toArray(EnemyKind[]::new), EnemyKind::key,
                kind -> context -> player(context, (debug, player) -> debug.spawn(player, kind, 1)));
        boss.then(Commands.literal("phase").then(Commands.argument("phase", IntegerArgumentType.integer(2, 9)).executes(context ->
                player(context, (debug, player) -> debug.bossPhase(player, IntegerArgumentType.getInteger(context, "phase"))))));
        boss.then(Commands.literal("kill").executes(context -> player(context, DebugControls::killBoss)));
        boss.then(Commands.literal("move").then(move(move -> (debug, player) -> debug.bossMove(player, move))));
        boss.then(Commands.literal("string").then(move(move -> (debug, player) -> debug.bossString(player, move))));
        boss.then(Commands.literal("stance").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(context ->
                player(context, (debug, player) -> debug.bossStance(player, IntegerArgumentType.getInteger(context, "percent"))))));
        boss.then(Commands.literal("trace").executes(context -> player(context, DebugControls::bossTrace)));
        return boss.then(Commands.literal("reload").executes(context -> anyone(context, this::reload)));
    }

    /** A move's name, suggested from every boss's moveset for its next fight, so a reload's new moves can be named too. */
    private RequiredArgumentBuilder<CommandSourceStack, String> move(Function<String, BiFunction<DebugControls, Player, DebugControls.Reply>> action) {
        return Commands.argument("move", StringArgumentType.word()).suggests(this::moves)
                .executes(context -> player(context, action.apply(StringArgumentType.getString(context, "move"))));
    }

    private CompletableFuture<Suggestions> moves(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        var typed = builder.getRemaining().toLowerCase(Locale.ROOT);
        host.current().debug().bossMoves().stream().filter(move -> move.startsWith(typed)).forEach(builder::suggest);
        return builder.buildFuture();
    }

    /** A broken file or section is refused with its error, whichever check found it, such as a number too large to read. */
    private DebugControls.Reply reload(DebugControls debug) {
        try {
            return debug.reloadBosses(bosses.get());
        } catch (IllegalStateException | IllegalArgumentException refusal) {
            return new DebugControls.Reply(false, refusal.getMessage());
        }
    }

    private LiteralArgumentBuilder<CommandSourceStack> quest() {
        return choices("quest", DebugControls.QuestStep.values(), DebugControls.QuestStep::key,
                step -> context -> player(context, (debug, player) -> debug.quest(player, step)))
                .then(Commands.literal("status").executes(context -> anyone(context, DebugControls::questStatus)));
    }

    private LiteralArgumentBuilder<CommandSourceStack> spawn() {
        var spawn = Commands.literal("spawn");
        for (var kind : EnemyKind.values()) {
            spawn.then(Commands.literal(kind.key())
                    .executes(context -> player(context, (debug, player) -> debug.spawn(player, kind, 1)))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_COUNT)).executes(context ->
                            player(context, (debug, player) -> debug.spawn(player, kind, IntegerArgumentType.getInteger(context, "count"))))));
        }
        return spawn;
    }

    /** {@code name} followed by one literal per option, so the client completes them and nothing needs parsing. */
    private static <T> LiteralArgumentBuilder<CommandSourceStack> choices(String name, T[] options, Function<T, String> key,
                                                                           Function<T, Command<CommandSourceStack>> run) {
        var node = Commands.literal(name);
        for (var option : options) {
            node.then(Commands.literal(key.apply(option)).executes(run.apply(option)));
        }
        return node;
    }

    private int anyone(CommandContext<CommandSourceStack> context, Function<DebugControls, DebugControls.Reply> action) {
        return reply(context, action.apply(host.current().debug()));
    }

    private int player(CommandContext<CommandSourceStack> context, BiFunction<DebugControls, Player, DebugControls.Reply> action) {
        if (!(context.getSource().getSender() instanceof Player player)) {
            return reply(context, new DebugControls.Reply(false, "Only a player can do that"));
        }
        return reply(context, action.apply(host.current().debug(), player));
    }

    private int reply(CommandContext<CommandSourceStack> context, DebugControls.Reply reply) {
        var sender = context.getSource().getSender();
        log.info("[zdebug] {}: /{}", sender.getName(), context.getInput());
        sender.sendMessage(Component.text(reply.text(), reply.ok() ? NamedTextColor.GRAY : NamedTextColor.RED));
        return reply.ok() ? Command.SINGLE_SUCCESS : 0;
    }
}
