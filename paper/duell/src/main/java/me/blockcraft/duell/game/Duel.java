package me.blockcraft.duell.game;

import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.duel.DuelRules;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.world.WaitingLobby;
import me.blockcraft.api.cosmetic.ChatTag;
import me.blockcraft.api.cosmetic.ChatTagChoice;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.CombatStyle;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.rush.RushKit;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.VoteMenu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.SerialTasks;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.duel.DuelPairRepository;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.duell.config.DuellConfig;
import me.blockcraft.duell.config.Spawns;
import me.blockcraft.duell.menu.VoteMenus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class Duel {
    public static final int MAX_PARTICIPANTS = 2;
    private static final int MIRROR_DRAWS = 2;
    private static final int REMATCH_SLOT = 2;
    private final Plugin plugin;
    private final DuellConfig config;
    private final Messages messages;
    private final Spawns spawns;
    private final DuelGames games;
    private final GameScoreboard scoreboard;
    private final DuelRatings ratings;
    private final StatsRepository stats;
    private final Random random = new Random();
    private final SerialTasks<UUID> recapWrites;
    private RoundSummary summary;
    private final Round round;
    private final LobbyCountdown lobbyCountdown;
    private final LobbyHotbar lobbyHotbar;
    private final NamespacedKey rematchKey;
    private Rematch rematch;
    private final DuelVote votes;
    private final DuelPairRepository pairs;
    private List<UUID> duellists = List.of();
    private DuelSeries series;
    private DuelGame current;
    private DuelRating activeRating = DuelRating.UNRATED;
    private final Map<UUID, UUID> rankedOpponents = new HashMap<>();
    private CombatStyle activeCombat;
    private boolean gameActive;
    private boolean frozen;
    private DuelMode mode;
    private String mapName;
    private Countdown roundTimer;
    private boolean stopped;
    /** A pair that agreed on the rules in the lobby; the proxy reserved this server for the two of them. */
    private record Challenge(UUID ticket, Set<UUID> pair, DuelRules rules) { }

    private Challenge challenge;
    private final Set<UUID> ready = new HashSet<>();

    public boolean challengeLocked() { return challenge != null; }

    public void cancelChallenge(UUID ticket) {
        if (challenge != null && challenge.ticket().equals(ticket) && isLobby()) {
            clearChallenge();
            lobbyCountdown.cancel();
            round.players().forEach(Player::closeInventory);
            updateLobby();
        }
    }

    private void clearChallenge() {
        challenge = null;
    }

    public void match(Player player, ProxyMessage.DuelMatch match) {
        if (!isLobby() || !isParticipant(player)) return;
        if (challenge == null || !challenge.ticket().equals(match.ticket())) {
            challenge = new Challenge(match.ticket(), Set.of(player.getUniqueId(), match.opponent()), match.rules());
            ready.clear();
        }
        updateLobby();
    }

    private void toggleReady(Player player) {
        if (!isLobby() || !isParticipant(player) || challenge != null) return;
        boolean now = !ready.contains(player.getUniqueId());
        if (now) ready.add(player.getUniqueId()); else ready.remove(player.getUniqueId());
        if (!now) lobbyCountdown.cancelUnlessForced();
        player.sendMessage(PaperLanguage.messages(messages, player).get(now ? "ready.you" : "ready.you-not"));
        opponentsOf(player).forEach(opponent -> opponent.sendMessage(PaperLanguage.messages(messages, opponent).get(now ? "ready.opponent" : "ready.opponent-not",
                Placeholder.unparsed("player", player.getName()))));
        updateLobby();
    }

    /** A challenge starts once its pair is here, a ranked pair at once, and two who met by chance once both are ready. */
    private boolean settled() {
        var here = participants().map(Player::getUniqueId).collect(Collectors.toSet());
        if (here.size() != MAX_PARTICIPANTS) return false;
        return challenge != null ? here.equals(challenge.pair()) : rankedPair() || ready.containsAll(here);
    }

    public Duel(Plugin plugin, GameConfig gameConfig, DuellConfig config, Messages messages, Spawns spawns,
                DuelGames games, StatsRepository stats, StatsMenus statsMenus, DuelRatings ratings, DuelPairRepository pairs) {
        this.plugin = plugin;
        this.config = config;
        this.activeCombat = config.combat();
        this.messages = messages;
        this.spawns = spawns;
        this.games = games;
        this.votes = new DuelVote(games.mapPresets());
        this.ratings = ratings;
        this.stats = stats;
        this.recapWrites = new SerialTasks<>(plugin);
        this.summary = nextSummary();
        this.round = new Round(plugin, new Arena(messages, Sounds.DUELL_JOIN), summary, MAX_PARTICIPANTS, gameConfig);
        this.scoreboard = new GameScoreboard(messages, round);
        this.lobbyCountdown = new LobbyCountdown(plugin, round, gameConfig, this::startRound);
        var voteMenus = new VoteMenus(this, messages);
        this.rematchKey = new NamespacedKey(plugin, "rematch-series");
        this.lobbyHotbar = new LobbyHotbar(plugin,
                List.of(new LobbyHotbar.Choice(MenuIcon.VOTE, viewer -> PaperLanguage.messages(messages, viewer).get("item.vote"), this::isLobby, voteMenus::openModes),
                        new LobbyHotbar.Choice(MenuIcon.START, viewer -> PaperLanguage.messages(messages, viewer).get("item.ready"),
                                () -> isLobby() && challenge == null && !rankedPair(), this::toggleReady),
                        new LobbyHotbar.Choice(MenuIcon.DUELL, viewer -> PaperLanguage.messages(messages, viewer).get("item.rematch"),
                                () -> round.phase() == GamePhase.ENDING && rematch != null, this::requestRematchFromItem)),
                statsMenus, lobbyCountdown);
        this.pairs = pairs;
        ratings.displayWhen(() -> !isLobby() && activeRating == DuelRating.RATED);
    }

    private RoundSummary nextSummary() {
        return new RoundSummary(plugin, messages, new RoundSummary.Rewards(config.killCoins(), config.winCoins()), stats, recapWrites);
    }

    public LobbyCountdown lobbyCountdown() { return lobbyCountdown; }
    public LobbyHotbar lobbyHotbar() { return lobbyHotbar; }
    public RushKit rushKit() { return games.rushKit(); }
    public boolean isLobby() { return round.phase() == GamePhase.LOBBY; }
    public boolean isIngame() { return round.phase() == GamePhase.INGAME; }
    public boolean isPlaying(DuelMode mode) { return isIngame() && gameActive && this.mode == mode; }
    public boolean isMode(DuelMode mode) { return this.mode == mode; }
    public boolean pvp() { return isIngame() && gameActive && !frozen && mode != DuelMode.SUPERJUMP; }
    public boolean frozen() { return frozen; }
    public DuelVote votes() { return votes; }
    public boolean isParticipant(Player player) { return round.isPlaying(player); }
    public Stream<Player> opponentsOf(Player player) { return participants().filter(other -> !other.equals(player)); }
    public Optional<Location> lobbySpawn() {
        return BlockcraftApi.get().waitingLobby().map(WaitingLobby::spawn).or(spawns::spawn);
    }
    public DuelSeries.Format formatChoice(UUID player) { return votes.formatChoice(player); }
    public DuelSeries.Format selectedFormat() {
        if (challenge != null) return challenge.rules().bestOf() == 3 ? DuelSeries.Format.TOUR : DuelSeries.Format.SINGLE;
        return !isLobby() && series != null ? series.schedule().size() == 3 ? DuelSeries.Format.TOUR : DuelSeries.Format.SINGLE
                : votes.selectedFormat(round.players().stream().map(Player::getUniqueId).toList());
    }
    public DuelRating ratingChoice(UUID player) { return votes.ratingChoice(player); }
    public boolean ratedEnabled() { return config.ratedEnabled(); }
    public DuelRating selectedRating() {
        if (challenge != null) return DuelRating.UNRATED;
        if (!isLobby()) {
            return activeRating;
        }
        return rankedPair() ? DuelRating.RATED
                : votes.selectedRating(round.players().stream().map(Player::getUniqueId).toList(), ratedEnabled());
    }

    /** The two in the lobby were paired by the proxy's ranked queue, so their series is rated whatever they vote. */
    public boolean rankedPair() {
        var players = round.players().stream().map(Player::getUniqueId).toList();
        return players.size() == MAX_PARTICIPANTS && players.getFirst().equals(rankedOpponents.get(players.getLast()))
                && players.getLast().equals(rankedOpponents.get(players.getFirst()));
    }

    public void rankedMatch(Player player, UUID opponent) {
        if (!isLobby() || !isParticipant(player)) {
            return;
        }
        rankedOpponents.put(player.getUniqueId(), opponent);
        if (rankedPair()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("rating.ranked"));
            updateLobby();
        }
        refreshScoreboards();
    }

    public void chooseRating(Player player, DuelRating rating) {
        if (challengeLocked()) return;
        if (!isLobby() || !isParticipant(player) || rating == DuelRating.RATED && !ratedEnabled()) {
            VoteMenu.closed(player, messages);
            return;
        }
        if (rankedPair()) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("rating.ranked-locked"));
            return;
        }
        var previous = votes.ratingChoice(player.getUniqueId());
        votes.chooseRating(player.getUniqueId(), rating);
        player.sendMessage(PaperLanguage.messages(messages, player).get("rating.chosen", Placeholder.component("rating", ratingName(PaperLanguage.messages(messages, player), rating))));
        if (rating == DuelRating.RATED && selectedRating() != DuelRating.RATED) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("rating.waiting"));
            if (previous != rating) {
                opponentsOf(player).forEach(opponent -> opponent.sendMessage(PaperLanguage.messages(messages, opponent).get("rating.request",
                        Placeholder.unparsed("player", player.getName()))));
            }
        }
        refreshScoreboards();
    }

    private static Component ratingName(Messages messages, DuelRating rating) {
        return messages.get(rating == DuelRating.RATED ? "rating.rated" : "rating.unrated");
    }

    public CombatStyle combatChoice(UUID player) { return votes.combatChoice(player, config.combat()); }
    public CombatStyle selectedCombat() {
        if (challenge != null) return challenge.rules().legacy() ? CombatStyle.LEGACY : CombatStyle.MODERN;
        return isLobby() ? votes.selectedCombat(round.players().stream().map(Player::getUniqueId).toList(), config.combat())
                : activeCombat;
    }

    public void chooseCombat(Player player, CombatStyle style) {
        if (challengeLocked()) return;
        if (!isLobby() || !isParticipant(player)) {
            VoteMenu.closed(player, messages);
            return;
        }
        var previous = combatChoice(player.getUniqueId());
        votes.chooseCombat(player.getUniqueId(), style);
        player.sendMessage(PaperLanguage.messages(messages, player).get("combat.chosen", Placeholder.component("combat", combatName(PaperLanguage.messages(messages, player), style))));
        if (selectedCombat() != style) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("combat.waiting", Placeholder.component("combat", combatName(PaperLanguage.messages(messages, player), selectedCombat()))));
            if (previous != style) {
                opponentsOf(player).forEach(opponent -> opponent.sendMessage(PaperLanguage.messages(messages, opponent).get("combat.request",
                        Placeholder.unparsed("player", player.getName()), Placeholder.component("combat", combatName(PaperLanguage.messages(messages, opponent), style)))));
            }
        }
    }

    public static Component combatName(Messages messages, CombatStyle style) {
        return messages.get(style == CombatStyle.LEGACY ? "combat.legacy" : "combat.modern");
    }

    public void chooseFormat(Player player, DuelSeries.Format format) {
        if (challengeLocked()) return;
        if (!isLobby() || !isParticipant(player)) {
            VoteMenu.closed(player, messages);
            return;
        }
        var previous = votes.formatChoice(player.getUniqueId());
        votes.chooseFormat(player.getUniqueId(), format);
        player.sendMessage(PaperLanguage.messages(messages, player).get("tour.format-chosen", Placeholder.component("format",
                PaperLanguage.messages(messages, player).get(format == DuelSeries.Format.TOUR ? "tour.format-tour" : "tour.format-single"))));
        if (format == DuelSeries.Format.TOUR && selectedFormat() != DuelSeries.Format.TOUR) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("tour.format-waiting"));
            if (previous != format) {
                opponentsOf(player).forEach(opponent -> opponent.sendMessage(PaperLanguage.messages(messages, opponent).get("tour.format-request",
                        Placeholder.unparsed("player", player.getName()))));
            }
        }
        refreshScoreboards();
    }

    public boolean rushParticipant(Player player) {
        return isPlaying(DuelMode.MLGRUSH) && isParticipant(player) && games.rushOwns(player.getLocation());
    }

    public void join(Player player) {
        if (challenge != null && isLobby() && !challenge.pair().contains(player.getUniqueId())) {
            ProxyMessaging.hub(plugin, player);
            return;
        }
        lobbySpawn().ifPresent(player::teleport);
        if (round.join(player)) {
            prepareLobby(player);
            if (settled()) lobbyCountdown.start();
        } else if (current != null) {
            current.spectate(player);
        }
        Tasks.sync(plugin, this::refreshScoreboards);
    }

    private void prepareLobby(Player player) {
        if (player.isDead()) {
            player.spigot().respawn();
        }
        PlayerReset.reset(player, GameMode.ADVENTURE);
        player.playerListName(null);
        lobbySpawn().ifPresent(location -> {
            player.teleport(location);
            player.setRespawnLocation(location, true);
        });
        lobbyHotbar.give(player);
    }

    private void prepareEnding(Player player) {
        if (player.isDead()) {
            return;
        }
        PlayerReset.reset(player, GameMode.ADVENTURE);
        lobbySpawn().ifPresent(location -> {
            player.teleport(location);
            player.setRespawnLocation(location, true);
        });
        lobbyHotbar.give(player);
        var item = player.getInventory().getItem(REMATCH_SLOT);
        if (rematch != null && item != null) {
            item.editMeta(meta -> meta.getPersistentDataContainer().set(rematchKey, PersistentDataType.STRING, rematch.identity()));
            player.getInventory().setItem(REMATCH_SLOT, item);
        }
    }

    private void requestRematchFromItem(Player player) {
        var identity = player.getInventory().getItemInMainHand().getPersistentDataContainer()
                .get(rematchKey, PersistentDataType.STRING);
        if (rematch != null) {
            rematch.request(player, identity);
        }
    }


    public void vanishChanged(Player player, boolean vanished) {
        if (vanished && isParticipant(player) && !isLobby()) {
            quit(player);
            round.watch(player);
        }
        if (isLobby()) {
            if (vanished) {
                votes.withdraw(player.getUniqueId());
                if (isParticipant(player)) {
                    lobbyPairChanged();
                }
            }
            Tasks.sync(plugin, this::updateLobby);
        }
        refreshScoreboards();
    }

    public void nickChanged(Player player) {
        if (selectedRating() == DuelRating.RATED) {
            ratings.refreshTab(player);
        }
        refreshScoreboards();
    }

    public void quit(Player player) {
        boolean left = round.leave(player);
        votes.withdraw(player.getUniqueId());
        if (left && isLobby()) {
            lobbyPairChanged();
        }
        rankedOpponents.remove(player.getUniqueId());
        ready.remove(player.getUniqueId());
        if (left && isIngame() && series != null) {
            closeGame();
            participants().findFirst().ifPresent(winner -> rewardWinner(winner, player));
            endRound();
        } else if (left && round.phase() == GamePhase.ENDING) {
            var completed = series;
            Tasks.sync(plugin, () -> {
                if (series == completed && round.phase() == GamePhase.ENDING) {
                    reopen(false);
                }
            });
        } else if (isLobby()) {
            Tasks.sync(plugin, this::updateLobby);
        }
        ratings.forget(player);
        if (challenge != null && challenge.pair().contains(player.getUniqueId())) {
            clearChallenge();
        }
        refreshScoreboards();
    }

    private void lobbyPairChanged() {
        lobbyCountdown.cancel();
        ready.clear();
        participants().map(Player::getUniqueId).forEach(votes::withdraw);
    }

    private void updateLobby() {
        if (!isLobby() || stopped) {
            return;
        }
        if (round.playerCount() < MAX_PARTICIPANTS) {
            lobbyCountdown.cancel();
            round.spectators().stream().filter(player -> !BlockcraftApi.get().isVanished(player))
                    .limit(MAX_PARTICIPANTS - round.playerCount()).forEach(this::join);
        }
        if (settled()) lobbyCountdown.start();
        participants().forEach(lobbyHotbar::refreshChoices);
        refreshScoreboards();
    }

    public void vote(Player voter, DuelVote.Choice choice) {
        if (challengeLocked()) return;
        if (!isLobby() || !isParticipant(voter)) {
            VoteMenu.closed(voter, messages);
            return;
        }
        var earlier = votes.cast(voter.getUniqueId(), choice);
        var messages = PaperLanguage.messages(this.messages, voter);
        var map = choice.map().isPresent()
                ? Component.text(mapName(choice.mode(), choice.map().getAsInt()))
                : messages.get("vote.random-map");
        VoteMenu.confirm(voter, messages, messages.get("vote.option",
                        Placeholder.component("mode", modeName(messages, choice.mode())), Placeholder.component("map", map)),
                earlier.filter(previous -> !previous.equals(choice)).isPresent());
        refreshScoreboards();
    }

    public void clearModeVote(Player player) {
        if (challengeLocked()) return;
        if (!isLobby() || !isParticipant(player)) {
            VoteMenu.closed(player, messages);
            return;
        }
        votes.clearChoice(player.getUniqueId());
        player.sendMessage(PaperLanguage.messages(messages, player).get("vote.cleared"));
        refreshScoreboards();
    }

    /** What /forcemap offers: the modes with a playable map, and each mode followed by one of its maps where it has several. */
    public List<String> forcibleModes() {
        return forcible().flatMap(this::forcibleChoices).map(this::forceOption).toList();
    }

    /**
     * /forcemap: the mode is settled, and so is its map when one follows it, else the map still comes from the votes;
     * empty for a mode or map that cannot be forced.
     */
    public Optional<Component> forceMode(String option, Messages localized) {
        return forcible().flatMap(this::forcibleChoices).filter(choice -> option.equalsIgnoreCase(forceOption(choice)))
                .findFirst().map(choice -> {
                    votes.force(choice);
                    refreshScoreboards();
                    return choice.map().isEmpty() ? modeName(localized, choice.mode()) : localized.get("vote.option",
                            Placeholder.component("mode", modeName(localized, choice.mode())),
                            Placeholder.component("map", Component.text(mapName(choice.mode(), choice.map().getAsInt()))));
                });
    }

    private Stream<DuelVote.Choice> forcibleChoices(DuelMode mode) {
        return Stream.concat(Stream.of(new DuelVote.Choice(mode, OptionalInt.empty())),
                forcibleMaps(mode).stream().map(map -> new DuelVote.Choice(mode, OptionalInt.of(map))));
    }

    private String forceOption(DuelVote.Choice choice) {
        return choice.map().stream().mapToObj(map -> choice.mode().configKey() + " " + mapName(choice.mode(), map)).findFirst()
                .orElse(choice.mode().configKey());
    }

    private List<Integer> forcibleMaps(DuelMode mode) {
        var maps = playableMaps(mode);
        return maps.size() > 1 ? maps : List.of();
    }

    /** The modes the vote offers: a seasonal one only while its season lasts. */
    public List<DuelMode> offeredModes() {
        return Arrays.stream(DuelMode.values()).filter(mode -> !mode.seasonal() || !playableMaps(mode).isEmpty()).toList();
    }

    private Stream<DuelMode> forcible() {
        return Arrays.stream(DuelMode.values()).filter(mode -> !playableMaps(mode).isEmpty());
    }

    public List<Integer> playableMaps(DuelMode mode) {
        if (mode == DuelMode.SUMO) { return List.of(1); }
        if (mode == DuelMode.THROW) { return config.throwFight().ammo(BlockcraftApi.get().calendar()).isPresent() ? List.of(1) : List.of(); }
        if (mode == DuelMode.MLGRUSH) { return games.rushMaps(); }
        return IntStream.rangeClosed(1, config.maps(mode).size())
                .filter(map -> spawns.hasMapSpawns(mode, map, MAX_PARTICIPANTS)).boxed().toList();
    }

    public String mapName(DuelMode mode, int map) {
        return mode == DuelMode.SUMO || mode == DuelMode.THROW ? messages.raw("sumo.map-name")
                : mode == DuelMode.MLGRUSH ? games.rushMapName(map) : config.maps(mode).get(map - 1);
    }

    public void respawn(PlayerRespawnEvent event) {
        var player = event.getPlayer();
        if (current != null && isParticipant(player)) {
            current.respawn(event);
        } else {
            lobbySpawn().ifPresent(event::setRespawnLocation);
            var completed = summary;
            Tasks.sync(plugin, () -> {
                if (!stopped && current == null && !isIngame() && summary == completed && player.isOnline() && !player.isDead() && isParticipant(player)) {
                    if (isLobby()) { prepareLobby(player); } else { prepareEnding(player); }
                }
            });
        }
    }

    public void refreshScoreboards() {
        if (stopped) { return; }
        if (round.phase() == GamePhase.ENDING) {
            var winners = summary.winnerNames();
            Bukkit.getOnlinePlayers().forEach(viewer -> scoreboard.showEnd(viewer, winners));
            return;
        }
        participants().forEach(participant -> {
            var messages = PaperLanguage.messages(this.messages, participant);
            scoreboard.showDuellist(participant, board(messages), ratingName(messages, selectedRating()),
                opponentsOf(participant).filter(participant::canSee).map(Player::getName).toList(),
                current != null && (mode == DuelMode.VS || mode == DuelMode.SUMO || mode == DuelMode.THROW || mode == DuelMode.MLGRUSH)
                        ? OptionalInt.of(current.progress(participant.getUniqueId())) : OptionalInt.empty(),
                isMode(DuelMode.SUMO) || isMode(DuelMode.THROW) || isMode(DuelMode.MLGRUSH), tourScore(participant));
        });
        Bukkit.getOnlinePlayers().stream().filter(player -> !isParticipant(player)).forEach(viewer -> {
            var messages = PaperLanguage.messages(this.messages, viewer);
            scoreboard.showSpectator(viewer, board(messages), participants().filter(viewer::canSee)
                    .map(participant -> duellistLine(messages, participant)).toList());
        });
    }

    private GameScoreboard.Board board(Messages messages) {
        return new GameScoreboard.Board(modeLine(messages), mapLine(messages),
                roundTimer == null ? config.countdowns().round() : roundTimer.remaining(), tourProgress(messages),
                series != null ? series.challenged() : challenge != null);
    }

    private Component modeLine(Messages messages) {
        if (mode != null) {
            return modeName(messages, mode);
        }
        if (votes.forced().isPresent()) {
            return modeName(messages, votes.forced().get());
        }
        return votes.leader()
                .map(leader -> messages.get("scoreboard.mode-leading", Placeholder.component("mode", modeName(messages, leader.mode()))))
                .orElseGet(() -> messages.get("scoreboard.mode-voting"));
    }

    /** Before the start, the map the vote leans to, if it leans to one. */
    private Component mapLine(Messages messages) {
        var name = mode != null ? Optional.ofNullable(mapName) : votes.leader().flatMap(leader ->
                leader.map().stream().mapToObj(map -> mapName(leader.mode(), map)).findFirst());
        return name.<Component>map(Component::text).orElseGet(() -> messages.get("scoreboard.map-random"));
    }

    private Component duellistLine(Messages messages, Player player) {
        String key = isMode(DuelMode.SUPERJUMP) ? "scoreboard.spectator-checkpoint"
                : isMode(DuelMode.VS) ? "scoreboard.spectator-kills"
                : isMode(DuelMode.SUMO) || isMode(DuelMode.THROW) || isMode(DuelMode.MLGRUSH) ? "scoreboard.spectator-points"
                : "scoreboard.spectator-player";
        int progress = current == null ? 0 : current.progress(player.getUniqueId());
        return messages.get(key, Placeholder.unparsed("player", player.getName()),
                Formatter.number("points", progress), Formatter.number("kills", progress), Formatter.number("checkpoint", progress));
    }

    private static Component modeName(Messages messages, DuelMode mode) {
        return messages.get("mode." + mode.configKey());
    }

    private Stream<Player> participants() {
        return round.players().stream();
    }

    private void startRound() {
        startRound(config.countdowns().freeze());
    }

    private void startRound(int freezeSeconds) {
        var players = round.players();
        if (!isLobby() || stopped || players.size() != MAX_PARTICIPANTS
                || players.stream().anyMatch(BlockcraftApi.get()::isVanished)) {
            return;
        }
        if (challenge != null && !players.stream().map(Player::getUniqueId).collect(Collectors.toSet()).equals(challenge.pair())) return;
        lobbyCountdown.cancel();
        duellists = players.stream().map(Player::getUniqueId).toList();
        var playable = new EnumMap<DuelMode, List<Integer>>(DuelMode.class);
        for (var candidate : DuelMode.values()) { playable.put(candidate, playableMaps(candidate)); }
        var requested = selectedFormat();
        activeRating = selectedRating();
        activeCombat = selectedCombat();
        var challenged = Optional.ofNullable(challenge).flatMap(agreed -> DuelMode.byConfigKey(agreed.rules().mode()))
                .filter(chosen -> !playable.get(chosen).isEmpty());
        if (challenged.isPresent()) {
            var maps = playable.get(challenged.get());
            series = DuelSeries.challenge(duellists, new DuelVote.Outcome(challenged.get(), maps.get(random.nextInt(maps.size()))),
                    challenge.rules().bestOf());
        } else {
            if (challenge != null) PaperLanguage.broadcast(language -> messages.forLanguage(language).get("challenge.unplayable"));
            series = new DuelSeries(duellists, DuelSeries.plan(requested, votes, playable, random));
        }
        var schedule = series.schedule();
        series.current().ifPresent(first -> round.map(mapName(first.mode(), first.map())));
        round.enter(GamePhase.INGAME);
        if (activeRating == DuelRating.RATED) { players.forEach(player -> ratings.load(player, this::refreshScoreboards)); }
        recognizeOpponents();
        if (requested == DuelSeries.Format.TOUR && schedule.size() == 1) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("tour.fallback"));
        } else if (isTour() && challenged.isEmpty()) {
            PaperLanguage.broadcast(language -> {
                var localized = messages.forLanguage(language);
                var modes = Component.join(net.kyori.adventure.text.JoinConfiguration.separator(Component.text(", ")),
                        schedule.stream().map(game -> modeName(localized, game.mode())).toList());
                return localized.get("tour.schedule", Placeholder.component("modes", modes));
            });
        }
        if (activeCombat != config.combat()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("combat.agreed", Placeholder.component("combat", combatName(messages.forLanguage(language), activeCombat))));
        }
        startGame(freezeSeconds);
    }

    private void startGame(int freezeSeconds) {
        if (!isIngame() || series == null || series.finished() || round.playerCount() != MAX_PARTICIPANTS || stopped) {
            return;
        }
        closeGame();
        var started = series;
        int index = started.gameIndex();
        var outcome = started.current().orElseThrow();
        mode = outcome.mode();
        mapName = mapName(mode, outcome.map());
        summary.nextGame();
        frozen = true;
        gameActive = true;
        var sides = new ArrayList<>(duellists);
        if (index % MAX_PARTICIPANTS != 0) { Collections.reverse(sides); }
        round.players().stream().filter(Player::isDead).forEach(player -> player.spigot().respawn());
        current = games.open(outcome, sides, summary, activeCombat, new DuelGames.Events() {
            @Override
            public void changed() {
                if (series == started && series.gameIndex() == index && gameActive) { refreshScoreboards(); }
            }
            @Override
            public void completed(Optional<UUID> winner) { finishGame(started, index, winner); }
        });
        round.spectators().forEach(current::spectate);
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("vote.result",
                Placeholder.component("mode", modeName(messages.forLanguage(language), mode)),
                Placeholder.component("map", Component.text(mapName))));
        Runnable activate = () -> {
            if (!stopped && isIngame() && series == started && series.gameIndex() == index && gameActive) {
                frozen = false;
                current.activate();
                startRoundTimer(started, index);
            }
        };
        refreshScoreboards();
        if (freezeSeconds == 0) {
            RoundStart.go(round.players());
            activate.run();
        } else {
            round.timer(RoundStart.freeze(plugin, freezeSeconds, round::players,
                    player -> {
                        var messages = PaperLanguage.messages(this.messages, player);
                        return messages.get("title.introduction", Placeholder.component("mode", modeName(messages, mode)),
                                Placeholder.component("map", mapLine(messages)));
                    }, activate));
        }
    }

    private void startRoundTimer(DuelSeries started, int index) {
        roundTimer = round.clock(new TimerBar(messages, "timer.round", config.countdowns().round()), remaining -> {
            if (round.clockOnSidebar()) { refreshScoreboards(); }
        }, () -> {
            if (series == started && series.gameIndex() == index && gameActive && current != null) {
                finishGame(started, index, current.timeoutWinner());
            }
        });
    }

    private void closeGame() {
        gameActive = false;
        frozen = false;
        if (current != null) {
            current.close();
            current = null;
        }
        round.stop();
        roundTimer = null;
    }

    private boolean isTour() {
        return series != null && series.schedule().size() == 3;
    }

    private List<Component> tourProgress(Messages messages) {
        if (isTour()) {
            return List.of(messages.get("scoreboard.tour-progress",
                    Formatter.number("game", Math.min(series.gameIndex() + 1, series.schedule().size())),
                    Formatter.number("total", series.schedule().size())));
        }
        return isLobby() && selectedFormat() == DuelSeries.Format.TOUR
                ? List.of(messages.get(challenge != null ? "challenge.best-of-three" : "tour.format-tour")) : List.of();
    }

    private Optional<Component> tourScore(Player player) {
        return isTour() ? opponentsOf(player).findFirst().map(opponent -> PaperLanguage.messages(messages, player).get("scoreboard.tour-score",
                Formatter.number("wins", series.wins(player.getUniqueId())),
                Formatter.number("opponent-wins", series.wins(opponent.getUniqueId())))) : Optional.empty();
    }

    private Component tourResult(Messages messages, Optional<Player> winner) {
        var mode = Placeholder.component("mode", modeName(messages, this.mode));
        return winner.map(player -> messages.get("tour.game-win", Placeholder.unparsed("player", player.getName()), mode))
                .orElseGet(() -> messages.get(series.challenged() ? "challenge.game-draw" : "tour.game-draw", mode));
    }

    private void finishGame(DuelSeries completed, int index, Optional<UUID> winner) {
        if (stopped || !gameActive || series != completed || !isIngame() || !series.complete(completed, index, winner)) {
            return;
        }
        winner.map(Bukkit::getPlayer).filter(player -> mode == DuelMode.VS || mode == DuelMode.SG)
                .filter(summary::undamaged).ifPresent(player -> summary.moment(player, "duell", "makellos"));
        closeGame();
        frozen = true;
        if (isTour()) {
            var winningPlayer = winner.map(Bukkit::getPlayer);
            round.players().forEach(player -> summary.note(player, tourResult(PaperLanguage.messages(messages, player), winningPlayer)));
            PaperLanguage.broadcast(language -> tourResult(messages.forLanguage(language), winningPlayer));
            broadcastTourScore();
        }
        if (series.finished()) {
            series.winner().map(Bukkit::getPlayer).ifPresent(this::rewardWinner);
            if (series.winner().isEmpty() && !isTour()) {
                PaperLanguage.broadcast(language -> messages.forLanguage(language).pick("round.draw"));
            }
            if (isTour()) {
                var note = series.challenged() ? "challenge.result-note" : "tour.result-note";
                round.players().forEach(player -> summary.note(player, PaperLanguage.messages(messages, player).get(note,
                        Formatter.number("score", series.wins(player.getUniqueId())), Formatter.number("games", series.gameIndex()))));
            }
            endRound();
            return;
        }
        int nextIndex = series.gameIndex();
        var next = series.current().orElseThrow();
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get("tour.next", Formatter.number("game", nextIndex + 1),
                    Formatter.number("total", series.schedule().size()), Placeholder.component("mode", modeName(localized, next.mode())),
                    Formatter.number("seconds", config.tourIntermission().toSeconds()));
        });
        refreshScoreboards();
        Tasks.sync(plugin, () -> {
            if (!stopped && series == completed && isIngame() && !gameActive && series.gameIndex() == nextIndex) {
                startGame(Math.toIntExact(config.tourIntermission().toSeconds()));
            }
        });
    }

    private void endRound() {
        closeGame();
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.ended"));
        var completed = series;
        var offered = new Rematch(plugin, messages, config.rematchWindow(),
                (player, opponent) -> validRematch(completed, player, opponent), (player, opponent) -> reopen(true));
        rematch = offered;
        if (round.endInPlace(offered::request)) {
            Tasks.sync(plugin, () -> {
                if (!stopped && series == completed && round.phase() == GamePhase.ENDING) {
                    round.players().stream().filter(Player::isDead).forEach(player -> player.spigot().respawn());
                }
            });
            rememberResult();
            var players = round.players();
            if (players.size() == MAX_PARTICIPANTS) {
                offered.offer(players.getFirst(), players.getLast());
                offered.offer(players.getLast(), players.getFirst());
                closeRematchLater(completed, offered);
            } else {
                Tasks.sync(plugin, () -> {
                    if (!stopped && series == completed && round.phase() == GamePhase.ENDING) { reopen(false); }
                });
            }
            players.forEach(this::prepareEnding);
            refreshScoreboards();
        }
    }

    private void closeRematchLater(DuelSeries completed, Rematch offered) {
        Tasks.later(plugin, config.rematchWindow().toSeconds() * 20L, () -> {
            if (stopped || series != completed || rematch != offered || round.phase() != GamePhase.ENDING) {
                return;
            }
            if (offered.awaiting()) {
                closeRematchLater(completed, offered);
            } else {
                reopen(false);
            }
        });
    }

    private boolean validRematch(DuelSeries completed, Player player, Player opponent) {
        return !stopped && completed != null && series == completed && round.phase() == GamePhase.ENDING
                && !player.equals(opponent) && player.isOnline() && opponent.isOnline()
                && round.playerCount() == MAX_PARTICIPANTS && isParticipant(player) && isParticipant(opponent)
                && completed.participants().contains(player.getUniqueId()) && completed.participants().contains(opponent.getUniqueId())
                && !BlockcraftApi.get().isVanished(player) && !BlockcraftApi.get().isVanished(opponent);
    }

    private void reopen(boolean samePair) {
        if (stopped || round.phase() != GamePhase.ENDING) { return; }
        closeGame();
        if (!samePair) {
            duellists.forEach(votes::withdraw);
            clearChallenge();
            ready.clear();
        }
        votes.clearForced();
        votes.clearRatings();
        rankedOpponents.clear();
        series = null;
        rematch = null;
        mode = null;
        mapName = null;
        activeRating = DuelRating.UNRATED;
        activeCombat = config.combat();
        summary = nextSummary();
        round.reopen(summary);
        round.players().forEach(this::prepareLobby);
        if (samePair) {
            startRound(0);
        } else {
            updateLobby();
        }
        refreshScoreboards();
    }

    private void broadcastTourScore() {
        if (duellists.size() != MAX_PARTICIPANTS) {
            return;
        }
        var first = Bukkit.getPlayer(duellists.getFirst());
        var second = Bukkit.getPlayer(duellists.getLast());
        if (first != null && second != null) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("tour.score", Placeholder.unparsed("first", first.getName()),
                    Formatter.number("first-score", series.wins(first.getUniqueId())),
                    Placeholder.unparsed("second", second.getName()),
                    Formatter.number("second-score", series.wins(second.getUniqueId()))));
        }
    }

    private void recognizeOpponents() {
        if (duellists.size() != MAX_PARTICIPANTS) {
            return;
        }
        var first = duellists.getFirst();
        var second = duellists.getLast();
        var started = series;
        Tasks.async(plugin, () -> pairs.met(first, second), familiar -> {
            var one = Bukkit.getPlayer(first);
            var two = Bukkit.getPlayer(second);
            if (familiar && series == started && isIngame() && one != null && two != null && isParticipant(one) && isParticipant(two)
                    && one.canSee(two) && two.canSee(one)) {
                one.sendMessage(PaperLanguage.messages(messages, one).get("mirror.familiar", Placeholder.unparsed("opponent", two.getName())));
                two.sendMessage(PaperLanguage.messages(messages, two).get("mirror.familiar", Placeholder.unparsed("opponent", one.getName())));
            }
        });
    }

    private void rememberResult() {
        if (duellists.size() != MAX_PARTICIPANTS) {
            return;
        }
        boolean draw = summary.winnerNames().isEmpty();
        var first = duellists.getFirst();
        var second = duellists.getLast();
        var completedPlayers = List.copyOf(duellists);
        String tag = ChatTagChoice.of(ChatTag.MIRROR).item();
        Tasks.async(plugin, () -> pairs.finish(first, second, draw, MIRROR_DRAWS, tag), unlocked -> {
            if (unlocked) {
                completedPlayers.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).forEach(player ->
                        player.sendMessage(PaperLanguage.messages(messages, player).get("mirror.inspection")));
            }
        });
    }

    private void rewardWinner(Player winner) {
        summary.awardWin(winner);
        opponentsOf(winner).findFirst().ifPresent(loser -> ratings.settle(activeRating, winner, loser, this::refreshScoreboards));
    }

    private void rewardWinner(Player winner, Player quitter) {
        summary.awardWin(winner);
        ratings.settle(activeRating, winner, quitter, this::refreshScoreboards);
    }

    public void shutdown() {
        stopped = true;
        lobbyCountdown.cancel();
        closeGame();
    }
}
