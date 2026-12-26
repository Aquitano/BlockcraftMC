package me.blockcraft.rush.game;

import io.papermc.paper.util.Tick;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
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
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.item.HotbarItem;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.shop.Unlocks;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.world.MapBundle;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.rush.config.RushConfig;
import me.blockcraft.rush.config.SpawnPoint;
import me.blockcraft.rush.config.Spawns;
import me.blockcraft.rush.menu.RushMenus;
import me.blockcraft.rush.scoreboard.GameScoreboard;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.OptionalInt;

public final class Game implements RoundHost.Game {

    private static final int SECONDS_PER_MINUTE = 60;
    private static final long RESPAWN_DELAY_TICKS = 1L;
    private static final int RESPAWN_BOOST_TICKS = 120;
    private static final int SKIP_TO_SECONDS = 10;

    private final RoundScope scope;
    private final RushConfig config;
    private final Spawns spawns;
    private final ArenaCopies arenas;
    private final int startSeconds;
    private final Messages messages;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown lobbyCountdown;
    private final GameScoreboard scoreboard;
    private final RushMenus menus;
    private final LobbyHotbar lobbyHotbar;
    private final LobbyEntrance entrance;

    private GamePhase phase = GamePhase.LOBBY;
    private boolean arenaPrepared;
    private Countdown clock;
    private final Map<UUID, Integer> emeralds = new HashMap<>();
    private final Map<UUID, Integer> lives = new HashMap<>();
    private final Map<UUID, Loadout> loadouts = new HashMap<>();
    private final Set<UUID> awaitingLoadout = new HashSet<>();
    private final SpawnProtection spawnProtection = new SpawnProtection();
    private final Set<UUID> spentEmeralds = new HashSet<>();
    private final Set<UUID> purchased = new HashSet<>();

    private record Loadout(ItemStack[] contents, ItemStack[] armor) {
    }

    /** The round's world loads {@code countdown.start} seconds before the start. */
    public Game(RoundScope scope, GameConfig gameConfig, RushConfig config, Spawns spawns, ArenaCopies arenas, Messages messages,
                StatsRepository stats, StatsMenus statsMenus, Unlocks unlocks, MapBundle map) {
        this.scope = scope;
        this.config = config;
        this.spawns = spawns;
        this.arenas = arenas;
        this.startSeconds = gameConfig.startSeconds();
        this.messages = messages;
        this.summary = new RoundSummary(scope, messages,
                new RoundSummary.Rewards(config.killCoins(), config.winCoins()), stats);
        this.round = new Round(scope, new Arena(messages, Sounds.RUSH_JOIN), summary, config.maxPlayers(), gameConfig);
        this.lobbyCountdown = new LobbyCountdown(scope, round, gameConfig, this::lobbySecond, this::beginSearch);
        this.scoreboard = new GameScoreboard(this, messages, round, map, config.maxPlayers());
        this.menus = new RushMenus(this, config, messages, spawns, unlocks);
        this.lobbyHotbar = new LobbyHotbar(scope,
                List.of(new LobbyHotbar.Choice(MenuIcon.EMERALDRUSH, player -> PaperLanguage.messages(messages, player).get("item.perks"), menus::openPerks)),
                statsMenus, lobbyCountdown);
        this.entrance = new LobbyEntrance(round, lobbyCountdown, lobbyHotbar, () -> spawns.get(SpawnPoint.LOBBY),
                () -> spawns.get(phase == GamePhase.LOBBY ? SpawnPoint.LOBBY : SpawnPoint.SPECTATOR),
                OptionalInt.empty(), player -> { });
    }

    public GamePhase phase() {
        return phase;
    }

    public GameScoreboard scoreboard() {
        return scoreboard;
    }

    @Override
    public void refreshAll() {
        scoreboard.refreshAll();
    }

    public RushMenus menus() {
        return menus;
    }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return lobbyCountdown;
    }

    public LobbyHotbar lobbyHotbar() {
        return lobbyHotbar;
    }

    public SpawnProtection spawnProtection() {
        return spawnProtection;
    }

    public int secondsLeft() {
        return clock == null ? 0 : clock.remaining();
    }

    public boolean isAlive(Player player) {
        return round.isPlaying(player);
    }

    public List<Player> alivePlayers() {
        return round.players();
    }

    public int emeralds(Player player) {
        return emeralds.getOrDefault(player.getUniqueId(), 0);
    }

    public void setEmeralds(Player player, int amount) {
        emeralds.put(player.getUniqueId(), amount);
    }

    public void addEmeralds(Player player, int amount) {
        emeralds.merge(player.getUniqueId(), amount, Integer::sum);
        summary.minedEmeralds(player, amount);
    }

    public boolean withdrawEmeralds(Player player, int amount) {
        if (emeralds(player) < amount) {
            return false;
        }
        emeralds.put(player.getUniqueId(), emeralds(player) - amount);
        if (amount > 0) {
            spentEmeralds.add(player.getUniqueId());
        }
        return true;
    }

    public void bought(Player player) {
        purchased.add(player.getUniqueId());
    }

    public List<String> winnerNames() {
        return summary.winnerNames();
    }

    public int lives(Player player) {
        return lives.getOrDefault(player.getUniqueId(), 0);
    }

    @Override
    public void join(Player player) {
        entrance.admit(player);
        scoreboard.refreshAll();
    }

    public void returnToPhaseSpawn(Player player) {
        spawns.teleport(player, switch (phase) {
            case LOBBY -> SpawnPoint.LOBBY;
            case SEARCH -> SpawnPoint.SEARCH;
            case SHOPPING -> SpawnPoint.SHOPPING;
            case DEATHMATCH, ENDING -> SpawnPoint.DEATHMATCH_1;
        });
    }


    @Override
    public void vanished(Player player) {
        if (phase != GamePhase.LOBBY && phase != GamePhase.ENDING && isAlive(player)) {
            leave(player);
            round.watch(player);
        }
    }

    @Override
    public void quit(Player player) {
        if (phase == GamePhase.DEATHMATCH && isAlive(player)) {
            lives.put(player.getUniqueId(), 1);
            round.dieOnQuit(player);
        }
        leave(player);
    }

    private void leave(Player player) {
        var id = player.getUniqueId();
        boolean wasPlaying = round.leave(player);
        emeralds.remove(id);
        lives.remove(id);
        loadouts.remove(id);
        awaitingLoadout.remove(id);
        if (wasPlaying) {
            checkWinner(true);
        }
        scoreboard.refreshAll();
    }

    public void skipSearch() {
        if (phase == GamePhase.SEARCH) {
            clock.remaining(Math.min(clock.remaining(), SKIP_TO_SECONDS));
        }
    }

    public void skipShopping() {
        if (phase == GamePhase.SHOPPING) {
            clock.remaining(Math.min(clock.remaining(), SKIP_TO_SECONDS));
        }
    }

    @Override
    public void close() {
        lobbyCountdown.cancel();
        round.stop();
    }

    private void lobbySecond(int remaining) {
        if (remaining <= startSeconds) {
            prepareArena();
        }
    }

    private void prepareArena() {
        if (!arenaPrepared) {
            arenaPrepared = true;
            arenas.prepare(scope, spawns, config.ores().radius());
        }
    }

    private void beginSearch() {
        prepareArena();
        setPhase(GamePhase.SEARCH);
        spawns.get(SpawnPoint.SEARCH).ifPresent(search -> OreVeins.seed(search, config.ores()));
        RoundStart.go(alivePlayers());
        PaperLanguage.broadcast(language -> messages.forLanguage(language).getJoined("search.started", Formatter.number("minutes", config.searchSeconds() / SECONDS_PER_MINUTE)));
        for (var player : alivePlayers()) {
            var pickaxe = Items.of(Material.IRON_PICKAXE).name(PaperLanguage.messages(messages, player).get("item.pickaxe")).edit(meta -> {
                meta.addEnchant(Enchantment.UNBREAKING, 10, true);
                meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
            }).build();
            PlayerReset.reset(player, GameMode.SURVIVAL);
            player.getWorld().spawnParticle(Particle.LARGE_SMOKE, player.getLocation(), 2);
            player.getInventory().addItem(pickaxe);
            spawns.teleport(player, SpawnPoint.SEARCH);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 1));
            config.combat().apply(player);
        }
        round.spectators().forEach(spectator -> spawns.teleport(spectator, SpawnPoint.SEARCH));
        startClock("timer.search", config.searchSeconds(), remaining -> {
            for (var player : alivePlayers()) {
                BlockcraftApi.get().notifications().status(player, PaperLanguage.messages(messages, player).get("search.actionbar", Formatter.number("emeralds", emeralds(player))));
            }
            switch (remaining) {
                case 120, 60 -> {
                    Sounds.NOTIFY.playToAll();
                    int minutes = remaining / SECONDS_PER_MINUTE;
                    broadcast(minutes == 1 ? "search.ends-minute" : "search.ends-minutes", Formatter.number("minutes", minutes));
                }
                case 15, 5 -> {
                    Sounds.NOTIFY.playToAll();
                    broadcast("search.ends-seconds", Formatter.number("seconds", remaining));
                }
                case 4, 3, 2, 1 -> Sounds.countdownTick(remaining);
                default -> {
                }
            }
        }, this::beginShopping);
        scoreboard.refreshAll();
    }

    private void beginShopping() {
        setPhase(GamePhase.SHOPPING);
        var titleTimes = Title.Times.times(Duration.ofMillis(1250), Duration.ofMillis(1250), Duration.ofMillis(1250));
        for (var player : alivePlayers()) {
            BlockcraftApi.get().notifications().important(player, Title.title(
                    PaperLanguage.messages(messages, player).get("shopping.title", Formatter.number("emeralds", emeralds(player))),
                    PaperLanguage.messages(messages, player).get("shopping.subtitle"), titleTimes), Sounds.COUNTDOWN_GO);
            player.sendMessage(PaperLanguage.messages(messages, player).get("shopping.info", Formatter.number("seconds", config.shoppingSeconds())));
            player.getInventory().clear();
            player.getInventory().setItem(4, GameItem.SHOP.build(MenuIcon.TOOL_SHOP.item().name(PaperLanguage.messages(messages, player).get("item.shop"))));
            if (player.getInventory().getItem(4) == null) {
                player.sendMessage(PaperLanguage.messages(messages, player).get("shopping.hint"));
            }
            spawns.teleport(player, SpawnPoint.SHOPPING);
            lives.put(player.getUniqueId(), config.lives());
        }
        round.spectators().forEach(spectator -> spawns.teleport(spectator, SpawnPoint.SHOPPING));
        startClock("timer.shopping", config.shoppingSeconds(), remaining -> {
            switch (remaining) {
                case 15, 5 -> {
                    Sounds.NOTIFY.playToAll();
                    broadcast("shopping.ends", Formatter.number("seconds", remaining));
                }
                case 4, 3, 2, 1 -> Sounds.countdownTick(remaining);
                default -> {
                }
            }
        }, this::beginDeathmatch);
        scoreboard.refreshAll();
    }

    private void beginDeathmatch() {
        setPhase(GamePhase.DEATHMATCH);
        broadcast("deathmatch.started");
        int spawnIndex = 0;
        for (var player : alivePlayers()) {
            Sounds.COUNTDOWN_GO.play(player);
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 80, 10));
            player.setGameMode(GameMode.SURVIVAL);
            removeHotbarItems(player);
            saveLoadout(player);
            spawns.teleport(player, spawns.deathmatch(spawnIndex++));
        }
        round.spectators().forEach(spectator -> spawns.teleport(spectator, SpawnPoint.DEATHMATCH_1));
        int trackerAfter = config.trackerAfterSeconds();
        startClock("timer.deathmatch", config.deathmatchSeconds(), remaining -> {
            if (remaining == config.deathmatchSeconds() - trackerAfter) {
                round.handOutTrackers(trackerAfter / SECONDS_PER_MINUTE,
                        viewer -> {
                            var localized = PaperLanguage.messages(messages, viewer);
                            return Items.of(Material.COMPASS).name(localized.get("item.compass"))
                                    .lore(localized.get("item.compass-lore")).build();
                        });
            }
            round.announceEnd(remaining);
        }, () -> {
            broadcast("deathmatch.draw");
            endRound();
        });
        scoreboard.refreshAll();
    }

    public void handleDeath(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        if (phase != GamePhase.DEATHMATCH || !isAlive(victim)) {
            return;
        }
        if (!awaitingLoadout.contains(victim.getUniqueId())) {
            saveLoadout(victim);
        }
        var death = summary.resolveDeath(event);
        death.broadcast();
        int remaining = Math.max(0, lives(victim) - 1);
        death.killer().ifPresent(slayer -> {
            summary.awardKill(slayer, victim, remaining == 0 ? Defeat.OUT : Defeat.LIFE);
            slayer.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 1));
        });
        summary.death(victim);
        lives.put(victim.getUniqueId(), remaining);
        if (remaining == 0) {
            boolean quit = round.quitting(victim);
            round.eliminate(victim);
            Tasks.later(scope, 1L, () -> checkWinner(quit));
        }
        round.respawn(victim, RESPAWN_DELAY_TICKS);
        scoreboard.refreshAll();
    }

    public void respawn(PlayerRespawnEvent event) {
        if (phase != GamePhase.DEATHMATCH && phase != GamePhase.ENDING) {
            return;
        }
        var player = event.getPlayer();
        if (round.isSpectator(player)) {
            spawns.get(SpawnPoint.DEATHMATCH_1).ifPresent(event::setRespawnLocation);
            return;
        }
        if (!isAlive(player)) {
            return;
        }
        spawns.get(spawns.randomDeathmatch()).ifPresent(event::setRespawnLocation);
        if (phase == GamePhase.ENDING) {
            return;
        }
        awaitingLoadout.add(player.getUniqueId());
        Tasks.sync(scope, () -> {
            awaitingLoadout.remove(player.getUniqueId());
            config.combat().apply(player);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, RESPAWN_BOOST_TICKS, 1));
            spawnProtection.protect(player, Tick.of(RESPAWN_BOOST_TICKS));
            var loadout = loadouts.get(player.getUniqueId());
            if (loadout != null) {
                player.getInventory().setContents(loadout.contents());
                player.getInventory().setArmorContents(loadout.armor());
            }
        });
    }

    public void saveLoadout(Player player) {
        var inventory = player.getInventory();
        loadouts.put(player.getUniqueId(), new Loadout(copy(inventory.getContents()), copy(inventory.getArmorContents())));
    }

    private static ItemStack[] copy(ItemStack[] stacks) {
        return Arrays.stream(stacks).map(stack -> stack == null ? null : stack.clone()).toArray(ItemStack[]::new);
    }

    /**
     * A win handed over by a leaving opponent earns no moments, so two accounts cannot farm them. A death asks a tick
     * later, so that everyone dying in the same tick is out first, and before the respawn, so that the dead respawn into
     * the ended round; when nobody is left, the round is a draw.
     */
    private void checkWinner(boolean opponentLeft) {
        if (phase == GamePhase.LOBBY || phase == GamePhase.ENDING || round.playerCount() > 1) {
            return;
        }
        if (round.playerCount() == 0) {
            broadcast("deathmatch.draw");
        }
        alivePlayers().forEach(winner -> {
            summary.awardWin(winner);
            if (opponentLeft) {
                return;
            }
            if (!purchased.contains(winner.getUniqueId())) {
                summary.moment(winner, "emeraldrush", "minimalist");
            }
            if (!spentEmeralds.contains(winner.getUniqueId()) && emeralds(winner) >= config.dagobertEmeralds()) {
                summary.moment(winner, "emeraldrush", "dagobert", Formatter.number("emeralds", emeralds(winner)));
            }
        });
        endRound();
    }

    private void endRound() {
        phase = GamePhase.ENDING;
        round.end();
        scoreboard.refreshAll();
    }

    /** Without boss bars the sidebar tells the time, so it follows the clock. */
    private void startClock(String barKey, int seconds, IntConsumer onSecond, Runnable onEnd) {
        clock = round.clock(new TimerBar(messages, barKey, seconds), remaining -> {
            onSecond.accept(remaining);
            if (round.clockOnSidebar()) {
                scoreboard.refreshAll();
            }
        }, onEnd);
    }

    private static void removeHotbarItems(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (HotbarItem.of(inventory.getItem(slot), GameItem.class).isPresent()) {
                inventory.setItem(slot, null);
            }
        }
    }

    private void broadcast(String key, TagResolver... resolvers) {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get(key, resolvers));
    }

    private void setPhase(GamePhase phase) {
        this.phase = phase;
        round.enter(phase.roundPhase());
    }
}
