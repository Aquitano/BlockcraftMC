package me.blockcraft.cores.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.menu.TeamRoster;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundScope;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.SpawnProtection;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.game.VoidLine;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.cores.arena.CoresMap;
import me.blockcraft.cores.config.CoresConfig;
import me.blockcraft.cores.menu.TeamMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.OptionalInt;

/**
 * One round of Cores, as GommeHD played it: red against blue, two cores each. Players pick a team in
 * the lobby; in the round they respawn without end, mine and craft their gear from what the map holds, and the
 * first team to break every enemy core wins. An enemy near a core sounds its team's alarm and mines it slowly.
 */
public final class CoresGame implements RoundHost.Game {

    private static final long RESPAWN_TICKS = 10L;
    private static final long WATCH_TICKS = 10L;
    private static final long WATCHES_PER_ALARM = 20L / WATCH_TICKS;
    private static final float RESPAWN_SATURATION = 10.0f;
    private static final Duration ALARM_HOLD = Duration.ofSeconds(2);
    private static final int FATIGUE_TICKS = 30;
    private static final double DEFAULT_BLOCK_REACH = 4.5;
    /** The server allows a break one block past the reach, measured to the block's nearest corner rather than its centre. */
    private static final double REACH_SLACK = 1.0 + Math.sqrt(3) / 2;
    private static final Title.Times CORE_TITLE = Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(2), Duration.ofMillis(500));

    private final RoundScope scope;
    private final CoresConfig config;
    private final Messages messages;
    private final CoresMap map;
    private final Teams teams;
    private final Kit kit;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown countdown;
    private final TeamRoster<Side> teamRoster;
    private final LobbyHotbar hotbar;
    private final LobbyEntrance entrance;
    private final GameSidebar sidebar;
    /** Who started the round for which team; a win counts for those of them still in it, also while away. */
    private final Map<UUID, Side> roster = new HashMap<>();
    private final SpawnProtection spawnProtection = new SpawnProtection();
    private BukkitTask watch;
    private long watches;
    private long previousWatch;
    private Optional<Side> winner = Optional.empty();
    private int secondsLeft;

    public CoresGame(RoundScope scope, GameConfig gameConfig, CoresConfig config, Messages messages, CoresMap map,
                     StatsRepository stats, StatsMenus statsMenus) {
        this.scope = scope;
        this.config = config;
        this.messages = messages;
        this.map = map;
        this.teams = new Teams(config.playersPerTeam());
        this.kit = new Kit(config.kit());
        this.summary = new RoundSummary(scope, messages, new RoundSummary.Rewards(config.killCoins(), config.winCoins()), stats);
        this.round = new Round(scope, new Arena(messages, Sounds.JOIN), summary, config.capacity(), gameConfig);
        round.backToLobby(this::backToLobby);
        round.playArea(map.world(), map.border().bounds());
        this.countdown = new LobbyCountdown(scope, round, gameConfig, this::start);
        this.teamRoster = TeamMenu.create(round, messages, teams, config.playersPerTeam(), this::choose);
        this.hotbar = new LobbyHotbar(scope, List.of(new LobbyHotbar.Choice(MenuIcon.TEAM, player -> PaperLanguage.messages(messages, player).get("item.team"),
                teamRoster::open)),
                statsMenus, countdown);
        this.sidebar = new GameSidebar(messages.get("scoreboard.title"), round);
        this.entrance = new LobbyEntrance(round, countdown, hotbar, () -> Optional.of(map.lobbySpawn()),
                () -> Optional.of(phase() == GamePhase.INGAME ? map.spectatorSpawn() : map.lobbySpawn()),
                OptionalInt.of(config.fullSeconds()), player -> { });
    }

    public GamePhase phase() {
        return round.phase();
    }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return countdown;
    }

    public LobbyHotbar hotbar() {
        return hotbar;
    }

    public SpawnProtection spawnProtection() {
        return spawnProtection;
    }

    public CoresMap map() {
        return map;
    }

    public int buildHeight() {
        return config.buildHeight();
    }

    /** Only during the round: afterwards everyone waits in the lobby, which the world protection rescues to. */
    public VoidLine voidLine() {
        return new VoidLine(round, config::voidHeight, () -> Optional.of(map.spectatorSpawn()).filter(spawn -> phase() == GamePhase.INGAME));
    }

    public boolean sameTeam(Player one, Player other) {
        return teams.sameSide(one.getUniqueId(), other.getUniqueId());
    }

    public List<Player> members(Side side) {
        return teams.members(side).stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList();
    }

    public boolean isPlaying(Player player) {
        return round.isPlaying(player);
    }

    @Override
    public void join(Player player) {
        if (round.rejoin(player)) {
            rejoined(player);
        } else {
            entrance.admit(player);
        }
        refreshAll();
    }


    /** Back within the time the round kept their place: at the side's spawn, protected, with what they carried. */
    private void rejoined(Player player) {
        var side = teams.of(player.getUniqueId());
        if (side.isEmpty()) {
            return;
        }
        BlockcraftApi.get().tabTeams().color(player, side.get().text());
        if (player.isDead()) {
            round.respawn(player, 1L);
            return;
        }
        PlayerReset.settle(player);
        player.teleport(map.spawn(side.get()));
        player.setGameMode(GameMode.SURVIVAL);
        config.combat().apply(player);
        spawnProtection.protect(player, Duration.ofSeconds(config.protectionSeconds()));
    }

    /** A player who drops out of the running round keeps their place for a while. */
    @Override
    public void quit(Player player) {
        round.dieOnQuit(player);
        if (round.stepOut(player, this::forfeited)) {
            refreshAll();
            return;
        }
        leave(player);
    }

    private void forfeited(UUID player) {
        roster.remove(player);
        var side = teams.leave(player);
        if (side.isPresent() && teams.members(side.get()).isEmpty()) {
            endRound(Optional.of(side.get().enemy()));
        }
        refreshAll();
    }

    private void leave(Player player) {
        boolean wasPlaying = round.leave(player);
        teams.leave(player.getUniqueId());
        BlockcraftApi.get().tabTeams().clearColor(player);
        if (phase() == GamePhase.INGAME && wasPlaying) {
            roster.remove(player.getUniqueId());
            for (var side : Side.values()) {
                if (teams.members(side).isEmpty()) {
                    endRound(Optional.of(side.enemy()));
                    break;
                }
            }
        }
        if (phase() == GamePhase.LOBBY) teamRoster.refresh();
        refreshAll();
    }

    @Override
    public void vanished(Player player) {
        if (phase() == GamePhase.INGAME && round.isPlaying(player)) {
            leave(player);
            round.watch(player);
        } else if (phase() == GamePhase.LOBBY) {
            teams.leave(player.getUniqueId());
            BlockcraftApi.get().tabTeams().clearColor(player);
            teamRoster.refresh();
            refreshAll();
        }
    }

    private void choose(Player player, Side side) {
        if (phase() != GamePhase.LOBBY || !round.isPlaying(player)) {
            return;
        }
        switch (teams.join(player.getUniqueId(), side)) {
            case ALREADY -> player.sendMessage(PaperLanguage.messages(messages, player).get("team.already"));
            case FULL -> {
                teamRoster.seatTaken(player);
                player.sendMessage(PaperLanguage.messages(messages, player).get("team.full"));
                Sounds.MENU_DENY.play(player);
            }
            case JOINED -> {
                Sounds.EQUIP.play(player);
                dress(player, side);
                player.sendMessage(PaperLanguage.messages(messages, player).get("team.joined", teamName(PaperLanguage.messages(messages, player), side)));
                teamRoster.refresh();
                refreshAll();
            }
        }
    }

    private void start() {
        teams.assignRest(round.players().stream().map(Player::getUniqueId).toList()).forEach((id, side) -> {
            var player = Bukkit.getPlayer(id);
            if (player != null) {
                dress(player, side);
                player.sendMessage(PaperLanguage.messages(messages, player).get("team.assigned", teamName(PaperLanguage.messages(messages, player), side)));
            }
        });
        if (Arrays.stream(Side.values()).anyMatch(side -> teams.size(side) == 0)) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("lobby.no-opponent"));
            teamRoster.refresh();
            countdown.start();
            return;
        }
        round.enter(GamePhase.INGAME);
        for (var player : round.players()) {
            var side = teams.of(player.getUniqueId()).orElseThrow();
            roster.put(player.getUniqueId(), side);
            PlayerReset.reset(player, GameMode.SURVIVAL);
            config.combat().apply(player);
            kit.give(player, side);
            player.teleport(map.spawn(side));
        }
        round.spectators().forEach(spectator -> spectator.teleport(map.spectatorSpawn()));
        RoundStart.go(round.players());
        for (var side : Side.values()) {
            var names = members(side).stream().map(Player::getName).toList();
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.team", teamName(messages.forLanguage(language), side), Placeholder.unparsed("players", String.join(", ", names))));
        }
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.start"));
        secondsLeft = config.roundSeconds();
        round.clock(new TimerBar(messages, "timer.round", config.roundSeconds()), remaining -> {
            secondsLeft = remaining;
            round.announceEnd(remaining);
            if (round.clockOnSidebar()) {
                refreshAll();
            }
        }, () -> endRound(Optional.empty()));
        watch = Bukkit.getScheduler().runTaskTimer(scope, this::watchCores, WATCH_TICKS, WATCH_TICKS);
        refreshAll();
    }

    /**
     * Alarms and slow hands: every enemy near a core rings its team's bell, and every one in reach of it mines with
     * Mining Fatigue.
     */
    private void watchCores() {
        long now = System.nanoTime();
        double alarm = (double) config.alarmRadius() * config.alarmRadius();
        boolean ring = ++watches % WATCHES_PER_ALARM == 0;
        boolean changed = false;
        for (var core : map.cores()) {
            if (core.isDestroyed()) {
                continue;
            }
            boolean wasAttacked = core.isUnderAttack(previousWatch);
            var center = core.center();
            for (var enemy : members(core.side().enemy())) {
                if (!enemy.getWorld().equals(center.getWorld()) || enemy.isDead()) {
                    continue;
                }
                double reach = blockReach(enemy);
                if (enemy.getEyeLocation().distanceSquared(center) <= reach * reach) {
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, FATIGUE_TICKS,
                            config.fatigueLevel(), true, false, true));
                }
                if (enemy.getLocation().distanceSquared(center) <= alarm
                        && core.sound(now, ALARM_HOLD.toNanos(), Duration.ofSeconds(config.alarmSeconds()).toNanos())) {
                    members(core.side()).forEach(member -> member.sendMessage(PaperLanguage.messages(messages, member).get("core.attacked", coreName(PaperLanguage.messages(messages, member), core))));
                }
            }
            if (ring && core.isUnderAttack(now)) {
                members(core.side()).forEach(Sounds.CORE_ALARM::play);
            }
            changed |= wasAttacked != core.isUnderAttack(now);
        }
        previousWatch = now;
        if (changed) {
            refreshAll();
        }
    }

    private static double blockReach(Player player) {
        var range = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        return (range == null ? DEFAULT_BLOCK_REACH : range.getValue()) + REACH_SLACK;
    }

    public Optional<Core> coreAt(Block block) {
        return map.cores().stream().filter(core -> !core.isDestroyed() && core.block().equals(block)).findFirst();
    }

    public void breakCore(BlockBreakEvent event, Core core) {
        var breaker = event.getPlayer();
        var side = teams.of(breaker.getUniqueId());
        if (side.isEmpty() || side.get() == core.side() || !round.isPlaying(breaker)) {
            event.setCancelled(true);
            if (side.isPresent() && side.get() == core.side()) {
                breaker.sendMessage(PaperLanguage.messages(messages, breaker).get("core.own"));
            }
            return;
        }
        event.setDropItems(false);
        event.setExpToDrop(0);
        var block = core.block();
        block.getWorld().playEffect(block.getLocation(), Effect.DESTROY_BLOCK, Material.BEACON.createBlockData());
        core.destroy();
        summary.awardCoins(breaker, config.coreCoins());
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("core.destroyed", coreName(messages.forLanguage(language), core), Placeholder.component("player", breaker.displayName())));
        Sounds.CORE_DESTROYED.playToAll();
        members(core.side()).forEach(member -> {
            var localized = PaperLanguage.messages(messages, member);
            var title = Title.title(localized.get("core.title"), localized.get("core.subtitle", coreName(localized, core)), CORE_TITLE);
            BlockcraftApi.get().notifications().important(member, title);
        });
        if (map.cores().stream().filter(each -> each.side() == core.side()).allMatch(Core::isDestroyed)) {
            endRound(Optional.of(core.side().enemy()));
        }
        refreshAll();
    }

    public void death(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        event.deathMessage(null);
        event.getDrops().removeIf(Kit::isKit);
        if (phase() != GamePhase.INGAME || !round.isPlaying(victim)) {
            event.getDrops().clear();
            return;
        }
        var death = summary.resolveDeath(event);
        death.broadcast();
        death.killer().ifPresent(killer -> {
            summary.awardKill(killer, victim, Defeat.RESPAWN);
            if (event.getDamageSource().getDirectEntity() instanceof AbstractArrow && config.bowKillArrows() > 0) {
                killer.getInventory().addItem(ItemStack.of(Material.ARROW, config.bowKillArrows())).values()
                        .forEach(rest -> killer.getWorld().dropItem(killer.getLocation(), rest));
            }
        });
        summary.death(victim);
        round.respawn(victim, RESPAWN_TICKS);
        refreshAll();
    }

    public void respawn(PlayerRespawnEvent event) {
        var player = event.getPlayer();
        if (phase() != GamePhase.INGAME) {
            event.setRespawnLocation(map.lobbySpawn());
            return;
        }
        var side = teams.of(player.getUniqueId());
        if (round.isPlaying(player) && side.isPresent()) {
            event.setRespawnLocation(map.spawn(side.get()));
            Tasks.sync(scope, () -> {
                if (phase() != GamePhase.INGAME) {
                    return;
                }
                config.combat().apply(player);
                kit.give(player, side.get());
                player.setSaturation(RESPAWN_SATURATION);
                spawnProtection.protect(player, Duration.ofSeconds(config.protectionSeconds()));
            });
        } else {
            event.setRespawnLocation(map.spectatorSpawn());
        }
    }

    private void endRound(Optional<Side> won) {
        if (phase() != GamePhase.INGAME) {
            return;
        }
        winner = won;
        if (watch != null) {
            watch.cancel();
        }
        won.ifPresent(side -> roster.entrySet().stream().filter(entry -> entry.getValue() == side).map(Map.Entry::getKey)
                .forEach(id -> Optional.ofNullable(Bukkit.getPlayer(id)).ifPresentOrElse(summary::awardWin, () -> summary.awardWin(id))));
        Bukkit.broadcast(Component.empty());
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return won.map(side -> localized.get("round.winner", teamName(localized, side)))
                    .orElseGet(() -> localized.get("round.draw"));
        });
        Bukkit.broadcast(Component.empty());
        for (var player : Bukkit.getOnlinePlayers()) {
            if (!player.isDead()) {
                backToLobby(player);
            }
        }
        round.end();
        refreshAll();
    }

    /** After the round everyone meets in the lobby again, seen by all, with nothing but the way out. */
    private void backToLobby(Player player) {
        Bukkit.getOnlinePlayers().forEach(other -> other.showPlayer(scope, player));
        PlayerReset.reset(player, GameMode.ADVENTURE);
        player.teleport(map.lobbySpawn());
        hotbar.giveHub(player);
    }

    @Override
    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    private void show(Player player) {
        var localized = PaperLanguage.messages(messages, player);
        var icons = GameSidebar.icons(player);
        var mapName = Component.text(map.name());
        switch (phase()) {
            case LOBBY -> sidebar.lobby(player, config.capacity(), mapName, List.of(new GameSidebar.Section(
                    localized.get("scoreboard.team", icons), GameSidebar.value(teams.of(player.getUniqueId())
                    .map(side -> side.displayName(localized)).orElseGet(() -> localized.get("scoreboard.no-team"))))));
            case INGAME -> {
                long now = System.nanoTime();
                var lines = new ArrayList<Component>();
                for (var core : map.cores()) {
                    var state = core.isDestroyed() ? "scoreboard.core-destroyed"
                            : core.isUnderAttack(now) ? "scoreboard.core-attacked" : "scoreboard.core-standing";
                    lines.add(localized.get(state, coreName(localized, core)));
                }
                sidebar.round(player, config.capacity(), secondsLeft, mapName, List.of(
                        new GameSidebar.Section(localized.get("scoreboard.cores", icons), lines),
                        new GameSidebar.Section(localized.get("scoreboard.kills", icons),
                                GameSidebar.value(Component.text(summary.kills(player))))));
            }
            case ENDING -> sidebar.end(player, winner.map(side -> localized.get("scoreboard.winner-team", teamName(localized, side))).stream().toList());
        }
    }

    private void dress(Player player, Side side) {
        BlockcraftApi.get().tabTeams().color(player, side.text());
        var inventory = player.getInventory();
        inventory.setChestplate(Items.of(Material.LEATHER_CHESTPLATE).color(side.dye()).build());
    }

    private static TagResolver teamName(Messages messages, Side side) {
        return Placeholder.component("team", side.displayName(messages));
    }

    private static TagResolver coreName(Messages messages, Core core) {
        return TagResolver.resolver(teamName(messages, core.side()), Placeholder.component("core", messages.get("core." + core.key())));
    }

    @Override
    public void close() {
        countdown.cancel();
        round.stop();
        Bukkit.getOnlinePlayers().forEach(BlockcraftApi.get().tabTeams()::clearColor);
    }
}
