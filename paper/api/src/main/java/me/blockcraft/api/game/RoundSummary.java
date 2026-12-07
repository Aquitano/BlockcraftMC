package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.achievement.Achievement;
import me.blockcraft.api.coins.Coins;
import me.blockcraft.api.cosmetic.KillEffect;
import me.blockcraft.api.cosmetic.WinEffect;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.task.SerialTasks;
import me.blockcraft.api.xp.XpReward;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.round.RoundRecap;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * What a round paid and who won it. A game feeds it while the round runs and calls {@link #show()} once at the
 * end; because every coin and every XP point of a round is handed out here, the result title names exactly what
 * was paid, the chat keeps the player's numbers and notes behind Details, and the wait before the lobby offers
 * another round or the lobby on the hotbar. Kill streaks
 * are counted here too and announced at the lengths {@link Streaks} names. The recap is also stored for every
 * participant, so the lobby can show it on request. Their numbers go into the game's stats table in one write:
 * the coins as points, and a loss for everyone knocked out or
 * beaten by a winner.
 *
 * <p>Every kill and death passes through here, so here they also become what the network makes of them: the
 * victim's title, the {@link Rivalries} of the players, the respects paid with an F in chat and the report button
 * for a cry of hacker.
 */
public final class RoundSummary {

    /** What a kill and a win pay; the amounts are the game's own {@code rewards} keys in its config.yml. */
    public record Rewards(int kill, int win) {
    }

    private static final Title.Times MOMENT = Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2500), Duration.ofMillis(500));
    private static final Title.Times RESULT = Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2500), Duration.ofMillis(350));
    private static final Title.Times RETURN_SECOND = Title.Times.times(Duration.ZERO, Duration.ofMillis(750), Duration.ofMillis(150));
    static final double HALF_A_HEART = 1.0;

    /** Details stay clickable past the restart countdown, which every game's config.yml sets for itself. */
    private static final ClickCallback.Options BUTTON = ClickCallback.Options.builder()
            .uses(ClickCallback.UNLIMITED_USES)
            .lifetime(Duration.ofMinutes(1))
            .build();

    private final Plugin plugin;
    /**
     * Where stats, coins, rivalries and the achievements they unlock are written: the plugin itself for a hosted round,
     * since its scope closes before a late write or the evaluation after it would get to run.
     */
    private final Plugin durable;
    private final BlockcraftApi api;
    private final Component game;
    private final Messages messages;
    private final Rewards rewards;
    private final StatsRepository stats;
    private final Map<UUID, Score> scores = new LinkedHashMap<>();
    private final Map<UUID, Optional<String>> winners = new LinkedHashMap<>();
    private String opponentWinner;
    private final Set<UUID> resultViewers = new HashSet<>();
    private final OutTitles outTitles = new OutTitles();
    private final Rivalries rivalries;
    private final Respects respects;
    private final Accusations accusations;
    private final DeathLines deathLines;
    private final RoundTracking tracking;
    private final SerialTasks<UUID> recapWrites;
    private boolean closed;
    private boolean secretKills;
    private boolean killSound = true;
    private boolean defeatTitles = true;
    private int coinFactor = 1;
    private boolean resultsShown;
    private boolean returning;
    private ReturnHotbar returnHotbar;

    /** {@code gameMessages} is the game's own file; it names the game as {@code game-name} and lends its prefix. */
    public RoundSummary(Plugin plugin, Messages gameMessages, Rewards rewards, StatsRepository stats) {
        this(plugin, gameMessages, rewards, stats,
                plugin instanceof RoundScope scope ? scope.host().recapWrites() : new SerialTasks<>(plugin));
    }

    public RoundSummary(Plugin plugin, Messages gameMessages, Rewards rewards, StatsRepository stats,
                        SerialTasks<UUID> recapWrites) {
        this.recapWrites = recapWrites;
        this.plugin = plugin;
        this.durable = plugin instanceof RoundScope scope ? scope.host().owner() : plugin;
        this.api = BlockcraftApi.get();
        this.game = gameMessages.get("game-name");
        this.messages = api.messages().prefixedLike(gameMessages);
        this.rewards = rewards;
        this.stats = stats;
        var config = api.roundConfig();
        this.rivalries = new Rivalries(durable, player -> api.nickRanks().of(player).isPresent(), messages,
                new RivalryRepository(api.database()), config.nemesisLead());
        this.respects = new Respects(plugin, messages, config.respectWindow());
        this.accusations = new Accusations(plugin, messages, config.accusationWindow(), config.accusations());
        this.deathLines = new DeathLines(messages);
        this.tracking = new RoundTracking(plugin, config.creditWindow(), config.curiosityMinimums());
        Bukkit.getPluginManager().registerEvents(tracking, plugin);
        Bukkit.getPluginManager().registerEvents(respects, plugin);
        Bukkit.getPluginManager().registerEvents(accusations, plugin);
    }

    /**
     * For a game whose kills must stay secret, as TTT's: a kill still counts and pays, but nobody hears of a streak,
     * no kill effect plays at the body, the victim's title names nobody, rivalries keep still and nobody pays
     * respects to the dead. Each of those would tell the living who killed whom.
     */
    public void keepKillsSecret() {
        secretKills = true;
    }

    /** For a game that plays a kill sound of its own, which the summary's would only double. */
    public void silenceKills() {
        killSound = false;
    }

    /** For a game that shows a victim their killer another way, as a kill cam does: no title names the killer. */
    public void withoutDefeatTitles() {
        defeatTitles = false;
    }

    /** Every coin the round pays from now on is paid {@code factor} times over, as on a day that pays double. */
    public void coinFactor(int factor) {
        coinFactor = Math.max(1, factor);
    }

    /** The round has started with these players; their rivalries load, and each hears of a nemesis among them. */
    void begin(List<Player> players) {
        tracking.begin(players);
        rivalries.load(players);
    }

    /** The death's line, and the killer a recent hit credits; asking uses that credit up. */
    public DeathLines.Death resolveDeath(PlayerDeathEvent event) {
        return deathLines.resolve(event, tracking.takeHit(event.getPlayer()));
    }

    /** Whoever joins the round as a player; everyone else is a spectator and only sees who won. */
    public void join(Player player) {
        score(player);
    }

    void entered(Player player) {
        tracking.join(player);
    }

    /** A player who left before the round started takes no part in it. */
    public void forget(Player player) {
        scores.remove(player.getUniqueId());
        tracking.forget(player);
    }

    /** Out of the round for good, which books a loss whoever wins. */
    public void eliminate(Player player) {
        score(player).eliminated = true;
        outTitles.eliminated(player.getUniqueId());
    }

    void respawned(Player player) {
        outTitles.respawned(player.getUniqueId());
    }

    /** Back in the round after an elimination, so the loss it booked no longer stands. */
    void revive(Player player) {
        score(player).eliminated = false;
        outTitles.revived(player.getUniqueId());
    }

    /**
     * Heads an elimination that no defeat title named, as a fall with nobody to blame. False when kills are secret,
     * for a game that tells its players they are out its own way.
     */
    boolean tellOut(Player player) {
        if (secretKills) {
            return false;
        }
        if (outTitles.takeUntitled(player.getUniqueId()) && defeatTitles) {
            var localized = PaperLanguage.messages(messages, player);
            moment(player, localized.get("defeat.out"), localized.get("defeat.spectating"));
        }
        return true;
    }

    /** A player who stepped out and never came back: a death and a loss, as a quit, unless they quit dead. */
    void forfeit(UUID player, boolean diedOnQuit) {
        var score = scores.get(player);
        if (score != null) {
            if (!diedOnQuit) {
                score.deaths++;
            }
            score.streak = 0;
            score.eliminated = true;
        }
    }

    /**
     * Pays the killer and plays their kill effect; the victim sees who beat them with how much health left, headed
     * by what the kill cost them. Unless {@link #keepKillsSecret kills are secret}, then it only pays.
     */
    public void awardKill(Player killer, Player victim, Defeat defeat) {
        if (killSound) {
            Sounds.KILL.play(killer);
        }
        var score = score(killer);
        score.kills++;
        score.streak++;
        score.bestStreak = Math.max(score.bestStreak, score.streak);
        score.xp += api.xp().award(killer, XpReward.KILL);
        pay(killer, rewards.kill());
        if (secretKills) {
            return;
        }
        accusations.killed(victim, killer);
        api.settings().get(killer, PlayerSetting.KILL_EFFECT).flatMap(KillEffect::byKey).ifPresent(effect -> effect.play(victim));
        if (api.streaks().announces(score.streak)) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("summary.streak",
                    Placeholder.unparsed("player", killer.getName()), Formatter.number("streak", score.streak)));
            Sounds.STREAK.play(killer);
        }
        defeated(victim, Component.text(killer.getName()), killer.getHealth(), defeat);
        rivalries.kill(killer, victim, standing -> avenge(killer, victim, standing));
    }

    /**
     * The victim's title alone: who beat them with how much health left, headed by what the kill cost them. For a
     * killer that is no player, such as a bot, which {@link #awardKill} cannot pay.
     */
    public void defeated(Player victim, Component killer, double health, Defeat defeat) {
        if (secretKills || !defeatTitles) {
            return;
        }
        var localized = PaperLanguage.messages(messages, victim);
        moment(victim, localized.get(switch (defeat) {
            case OUT -> "defeat.out";
            case LIFE -> "defeat.life";
            case POINT -> "defeat.point";
            case RESPAWN -> "defeat.respawn";
        }), localized.get("defeat.subtitle", Placeholder.component("killer", killer),
                Placeholder.unparsed("hearts", hearts(health))));
        if (defeat != Defeat.POINT) {
            outTitles.killerNamed(victim.getUniqueId());
        }
    }

    /** A line of the player's own recap, shown after their numbers. */
    public void note(Player player, Component line) {
        score(player).notes.add(line);
    }

    public int kills(Player player) {
        var score = scores.get(player.getUniqueId());
        return score == null ? 0 : score.kills;
    }

    /** Cooperative mob kills count toward stats without player rivalries or PvP kill XP. */
    public void awardMobKill(Player player) {
        awardMobKill(player, rewards.kill());
    }

    public void awardMobKill(Player player, int coins) {
        score(player).kills++;
        pay(player, coins);
    }

    public boolean undamaged(Player player) {
        return tracking.undamaged(player);
    }

    /** Starts another game within this round, retaining cumulative rewards, stats and the best kill streak. */
    public void nextGame() {
        tracking.nextGame();
        scores.values().forEach(score -> score.streak = 0);
    }

    /** Grants the moment achievement {@code game.name} and adds its {@code moments.<name>} line to the player's recap. */
    public void moment(Player player, String game, String name, TagResolver... resolvers) {
        note(player, PaperLanguage.messages(messages, player).get("moments." + name, resolvers));
        api.achievements().grant(player, game, name);
    }

    public void minedEmeralds(Player player, int amount) {
        tracking.minedEmeralds(player, amount);
    }

    public List<String> winnerNames() {
        return opponentWinner == null ? winners.values().stream().flatMap(Optional::stream).toList() : List.of(opponentWinner);
    }

    public void defeatedBy(String opponent) {
        opponentWinner = opponent;
    }

    public void death(Player victim) {
        tracking.died(victim);
        var score = score(victim);
        score.deaths++;
        score.streak = 0;
        if (!secretKills) {
            respects.died(victim);
        }
    }

    /** Pays the winner and plays their win effect; a win on half a heart or less is a close call. */
    public void awardWin(Player winner) {
        api.settings().get(winner, PlayerSetting.WIN_EFFECT).flatMap(WinEffect::byKey).ifPresent(effect -> effect.play(winner));
        winners.put(winner.getUniqueId(), Optional.of(winner.getName()));
        var score = score(winner);
        score.xp += api.xp().award(winner, XpReward.WIN);
        pay(winner, rewards.win());
        if (!winner.isDead() && winner.getHealth() <= HALF_A_HEART) {
            moment(winner, Achievement.NETWORK, "haarscharf");
        }
    }

    /**
     * A winner who is not online at the end, such as a teammate away in the rejoin window: the win and its pay, no
     * effect. They are listed under the name others saw when they left, and not listed without one.
     */
    public void awardWin(UUID winner) {
        Optional.ofNullable(scores.get(winner)).ifPresent(score -> awardWin(winner, score.shownOnLeaving));
    }

    /** Keeps the name others see the player under as they step out of the round or leave it; a vanished player has none. */
    void leaving(Player player) {
        Optional.ofNullable(scores.get(player.getUniqueId())).ifPresent(score ->
                score.shownOnLeaving = api.isVanished(player) ? Optional.empty() : Optional.of(player.getName()));
    }

    /**
     * As {@link #awardWin(UUID)}, listed among the winners as {@code shownAs}, the name others last saw them under, and
     * not listed without one. The real name, which the win is booked under, may be one a nick was hiding.
     */
    public void awardWin(UUID winner, Optional<String> shownAs) {
        var score = scores.get(winner);
        if (score == null) {
            return;
        }
        winners.put(winner, shownAs);
        score.xp += api.xp().award(winner, XpReward.WIN);
        awardCoins(winner, rewards.win());
    }

    /** Returns the paid amount, including the round's multiplier, and records it in the recap. */
    public int awardCoins(Player player, int coins) {
        return pay(player, coins);
    }

    /**
     * As {@link #awardCoins(Player, int)}, for a participant who is not online when paid, booked under their real name;
     * nothing for anyone who took no part in the round.
     */
    public int awardCoins(UUID participant, int coins) {
        var score = scores.get(participant);
        if (score == null) {
            return 0;
        }
        return credit(coins * coinFactor, () -> score, paid -> Coins.award(durable, participant, score.name, paid));
    }

    public void show() {
        show(player -> ProxyMessaging.play(plugin, player, api.server().group()));
    }

    public void show(Consumer<Player> playAgain) {
        tracking.stop();
        var curiosity = tracking.curiosity(id -> {
            var player = Bukkit.getPlayer(id);
            return player != null && !api.isVanished(player);
        });
        var participants = Bukkit.getOnlinePlayers().stream().filter(player -> scores.containsKey(player.getUniqueId())).toList();
        if (api.roundConfig().nightOwl().includes(api.calendar().now().getHour())) {
            participants.forEach(player -> moment(player, Achievement.NETWORK, "nachteule"));
        }
        int participation = api.xp().award(participants, XpReward.PARTICIPATION);
        participants.forEach(player -> score(player).xp += participation);
        var names = String.join(", ", winnerNames());
        store(names);
        book(participants);
        resultsShown = true;
        returnHotbar = new ReturnHotbar(plugin, messages, () -> !closed, playAgain);
        Bukkit.getPluginManager().registerEvents(returnHotbar, plugin);
        for (var player : Bukkit.getOnlinePlayers()) {
            var localized = PaperLanguage.messages(messages, player);
            var winnerLine = winnerNames().isEmpty()
                    ? localized.get("summary.draw")
                    : localized.get("summary.winner", Placeholder.unparsed("winner", names));
            var spectatorResult = winnerNames().isEmpty() ? localized.get("summary.result.draw")
                    : localized.get("summary.result.winner", Placeholder.unparsed("winner", names));
            var score = scores.get(player.getUniqueId());
            var result = localized.get(winners.containsKey(player.getUniqueId()) ? "summary.result.win"
                    : winnerNames().isEmpty() ? "summary.result.draw" : "summary.result.lose", Placeholder.unparsed("winner", names));
            var lines = details(localized, score, winnerLine, curiosity.map(fact -> localized.get("curiosity." + fact.kind().key(),
                    Placeholder.unparsed("player", Bukkit.getPlayer(fact.player()).getName()), Formatter.number("value", fact.value()))));
            var details = detailsButton(player, lines);
            player.sendMessage(score == null
                    ? localized.get("summary.spectator", Placeholder.component("game", game),
                    Placeholder.component("result", spectatorResult), Placeholder.component("details", details))
                    : score.compact(localized, game, result, details));
            showResult(player);
        }
    }

    void showResult(Player player) {
        if (!resultsShown || closed || returning || !player.isOnline() || player.isDead()
                || !resultViewers.add(player.getUniqueId())) {
            return;
        }
        var sound = scores.containsKey(player.getUniqueId())
                ? winners.containsKey(player.getUniqueId()) ? Sounds.WIN : Sounds.LOSE : null;
        var score = scores.get(player.getUniqueId());
        var localized = PaperLanguage.messages(messages, player);
        var rewards = score == null ? Optional.<Component>empty() : score.rewards(localized);
        api.notifications().important(player, resultTitle(localized, winners.keySet(), winnerNames(), player.getUniqueId(), rewards), sound);
    }

    /**
     * Whoever earned something reads what under the result; a winner or a draw without rewards reads nothing more,
     * and anyone else who earned nothing, such as a spectator, reads who won.
     */
    static Title resultTitle(Messages messages, Set<UUID> winners, List<String> names, UUID viewer,
                             Optional<Component> rewards) {
        if (names.isEmpty()) {
            return Title.title(messages.get("summary.ending.draw"), rewards.orElse(Component.empty()), RESULT);
        }
        if (winners.contains(viewer)) {
            return Title.title(messages.get("summary.ending.win"), rewards.orElse(Component.empty()), RESULT);
        }
        return Title.title(messages.get("summary.ending.finished"),
                rewards.orElseGet(() -> messages.get(names.size() == 1 ? "summary.ending.winner" : "summary.ending.winners",
                        Placeholder.unparsed("winner", String.join(", ", names)))), RESULT);
    }

    /** Hands the way on out again every second, so a player who respawns or whose inventory the game resets keeps it. */
    void offerReturn() {
        if (closed || returnHotbar == null) {
            return;
        }
        Bukkit.getOnlinePlayers().stream().filter(player -> !player.isDead()).forEach(returnHotbar::give);
    }

    void returningIn(int seconds) {
        if (closed) {
            return;
        }
        returning = true;
        Bukkit.getOnlinePlayers().forEach(player -> {
            var localized = PaperLanguage.messages(messages, player);
            var title = Title.title(localized.get("summary.ending.seconds", Formatter.number("seconds", seconds)),
                    localized.get("summary.ending.lobby"), RETURN_SECOND);
            api.notifications().important(player, title);
            Sounds.countdownTick(player, seconds);
        });
    }

    private List<Component> details(Messages messages, Score score, Component winner, Optional<Component> curiosity) {
        var lines = new ArrayList<Component>();
        lines.add(messages.get("summary.game", Placeholder.component("game", game)));
        lines.add(winner);
        if (score != null) {
            lines.addAll(score.details(messages));
        }
        curiosity.ifPresent(lines::add);
        return List.copyOf(lines);
    }

    /** The respects still being paid are said now, before the restart sends everyone away. */
    void closeRespects() {
        respects.closeAll();
        tracking.stop();
    }

    void close() {
        closed = true;
        closeRespects();
        rivalries.close();
        HandlerList.unregisterAll(tracking);
        HandlerList.unregisterAll(respects);
        HandlerList.unregisterAll(accusations);
        if (returnHotbar != null) {
            HandlerList.unregisterAll(returnHotbar);
        }
    }

    private void avenge(Player killer, Player nemesis, Standings.Standing standing) {
        var resolvers = TagResolver.resolver(Placeholder.unparsed("nemesis", nemesis.getName()),
                Formatter.number("won", standing.won()), Formatter.number("lost", standing.lost()));
        var localized = PaperLanguage.messages(messages, killer);
        moment(killer, localized.get("nemesis.revenge-title"), localized.get("nemesis.revenge-subtitle", resolvers));
        moment(killer, Achievement.NETWORK, "rache", resolvers);
    }

    private void moment(Player player, Component title, Component subtitle) {
        if (!closed && !resultsShown) {
            api.notifications().important(player, Title.title(title, subtitle, MOMENT));
        }
    }

    /** Health in hearts as the bar draws it, where a started half heart shows whole, with a German decimal comma. */
    static String hearts(double health) {
        int halves = (int) Math.ceil(health);
        return halves % 2 == 0 ? String.valueOf(halves / 2) : halves / 2 + ",5";
    }

    /** Every participant's recap remains available in the lobby; those who left early get theirs too. */
    private void store(String names) {
        var recaps = new LinkedHashMap<UUID, RoundRecap>();
        scores.forEach((id, score) -> recaps.put(id, new RoundRecap(api.server().group(), winners.containsKey(id), names,
                score.kills, score.deaths, score.bestStreak, score.coins, score.xp)));
        recapWrites.run(List.copyOf(recaps.keySet()), api.writes().retrying(() -> api.recaps().save(recaps)));
    }

    private void book(List<? extends Player> participants) {
        var rows = new ArrayList<StatsRepository.Row>();
        scores.forEach((id, score) -> {
            var delta = score.stats(winners.containsKey(id), !winnerNames().isEmpty());
            if (!delta.equals(Stats.EMPTY)) {
                rows.add(new StatsRepository.Row(id, score.name, delta));
            }
        });
        var write = api.writes().retrying(() -> stats.add(rows));
        Tasks.async(durable, () -> {
            try {
                write.run();
            } catch (DatabaseException e) {
                plugin.getSLF4JLogger().warn("Could not book the round's stats", e);
            }
            return participants;
        }, players -> api.achievements().afterRound(api.server().group(), players));
    }

    private Component detailsButton(Player viewer, List<Component> lines) {
        var localized = PaperLanguage.messages(messages, viewer);
        return localized.get("summary.details")
                .hoverEvent(HoverEvent.showText(localized.get("summary.details-hover")))
                .clickEvent(ClickEvent.callback(audience -> {
                    if (audience == viewer) {
                        Tasks.sync(plugin, () -> {
                            if (viewer.isOnline()) {
                                Sounds.MENU_CLICK.play(viewer);
                                lines.forEach(viewer::sendMessage);
                            }
                        });
                    }
                }, BUTTON));
    }

    private int pay(Player player, int coins) {
        return credit(coins * coinFactor, () -> score(player), paid -> Coins.award(durable, player, paid));
    }

    /** Pays {@code paid} into the wallet and the round's score, which the stats and the recap both read. */
    static int credit(int paid, Supplier<Score> score, IntConsumer wallet) {
        if (paid > 0) {
            wallet.accept(paid);
            score.get().coins += paid;
        }
        return Math.max(0, paid);
    }

    private Score score(Player player) {
        return scores.computeIfAbsent(player.getUniqueId(), id -> new Score(api.realName(player)));
    }

    static final class Score {
        final String name;
        int kills;
        int deaths;
        int streak;
        int bestStreak;
        int coins;
        int xp;
        boolean eliminated;
        Optional<String> shownOnLeaving = Optional.empty();
        final List<Component> notes = new ArrayList<>();

        Score(String name) {
            this.name = name;
        }

        Component compact(Messages messages, Component game, Component result, Component details) {
            return messages.get(coins > 0 ? "summary.compact" : "summary.compact-xp", Placeholder.component("game", game),
                    Placeholder.component("result", result), Formatter.number("coins", coins), Formatter.number("xp", xp),
                    Placeholder.component("details", details));
        }

        Optional<Component> rewards(Messages messages) {
            var paid = TagResolver.resolver(Formatter.number("coins", coins), Formatter.number("xp", xp));
            if (coins > 0 && xp > 0) {
                return Optional.of(messages.get("summary.ending.rewards", paid));
            }
            if (coins > 0) {
                return Optional.of(messages.get("summary.ending.coins", paid));
            }
            if (xp > 0) {
                return Optional.of(messages.get("summary.ending.xp", paid));
            }
            return Optional.empty();
        }

        List<Component> details(Messages messages) {
            var lines = new ArrayList<Component>();
            lines.add(messages.get("summary.kills", Formatter.number("kills", kills)));
            lines.add(messages.get("summary.deaths", Formatter.number("deaths", deaths)));
            if (bestStreak > 1) {
                lines.add(messages.get("summary.streak-best", Formatter.number("streak", bestStreak)));
            }
            lines.add(messages.get("summary.coins", Formatter.number("coins", coins)));
            lines.add(messages.get("summary.xp", Formatter.number("xp", xp)));
            lines.addAll(notes);
            return List.copyOf(lines);
        }

        /**
         * A draw costs nobody still standing a loss; a won round costs everyone else one, once. A winner who was out
         * before the end, as a team game's can be, books the win alone.
         */
        Stats stats(boolean won, boolean decided) {
            boolean lost = !won && (eliminated || decided);
            return new Stats(kills, deaths, won ? 1 : 0, lost ? 1 : 0, coins);
        }
    }
}
