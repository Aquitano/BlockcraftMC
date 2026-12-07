package me.blockcraft.endergames.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.kit.KitSelection;
import me.blockcraft.api.kit.KitShop;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.LootChests;
import me.blockcraft.api.game.LootTable;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundScope;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.endergames.config.EnderGamesConfig;
import me.blockcraft.endergames.kit.Kit;
import me.blockcraft.endergames.kit.KitAbilities;
import me.blockcraft.endergames.kit.KitPlayers;
import me.blockcraft.endergames.world.RoundWorld;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import java.util.OptionalInt;

/**
 * One round of EnderGames, as GommeHD played it: survival games in a world nobody has seen before. Every
 * player brings a kit; after a short protection time it is every player for themselves until one is left. Ender
 * chests with loot wander the map, two players trade places now and then, and the border closes in towards the end.
 */
public final class EnderGamesGame implements KitPlayers, RoundHost.Game {

    private static final Set<Integer> PROTECTION_ANNOUNCEMENTS = Set.of(60, 30, 10, 5, 4, 3, 2, 1);
    private static final int SECONDS_PER_MINUTE = 60;
    private static final long TICKS_PER_SECOND = 20L;
    private static final int ISLAND_WARNING = 10;
    private static final int SLOW_FALL_TICKS = 30 * 20;

    private final RoundScope plugin;
    private final EnderGamesConfig config;
    private final Messages messages;
    private final RoundWorld world;
    private final Runnable generateNextWorld;
    private final Location lobbySpawn;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown countdown;
    private final LobbyHotbar hotbar;
    private final LobbyEntrance entrance;
    private final GameSidebar sidebar;
    private final KitAbilities abilities;
    private final EnderChests enderChests;
    private final LootChests startLoot;
    private final LootChests islandEnderLoot;
    private final PlayerSwaps swaps;
    private final KitSelection<Kit> kits;
    private final int startSeconds;
    private boolean frozen;
    private boolean protection;
    private boolean startWhenReady;
    private BukkitTask chestTask;
    private Countdown protectionTimer;
    private Countdown fightTimer;

    public EnderGamesGame(RoundScope plugin, GameConfig gameConfig, EnderGamesConfig config, Messages messages,
                          RoundWorld world, Runnable generateNextWorld, Location lobbySpawn, StatsRepository stats,
                          StatsMenus statsMenus) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.world = world;
        this.generateNextWorld = generateNextWorld;
        this.lobbySpawn = lobbySpawn;
        this.startSeconds = gameConfig.startSeconds();
        this.summary = new RoundSummary(plugin, messages, new RoundSummary.Rewards(config.rewards().kill(), config.rewards().win()), stats);
        this.round = new Round(plugin, new Arena(messages, Sounds.JOIN), summary, config.maxPlayers(), gameConfig);
        this.countdown = new LobbyCountdown(plugin, round, gameConfig, this::start);
        this.kits = new KitSelection<>(plugin, round, PlayerSetting.ENDERGAMES_KIT, Kit.BARBAR, config.kits()::free, this::show);
        var kitShop = new KitShop<>(messages, kits, config.kits(), (localized, kit) -> Stream.of("contents", "ability")
                .flatMap(part -> localized.getLines("kit." + kit.key() + "." + part).stream()).toList());
        this.hotbar = new LobbyHotbar(plugin, List.of(new LobbyHotbar.Choice(MenuIcon.ENDERGAMES, player -> PaperLanguage.messages(messages, player).get("item.kits"),
                kitShop::open)), statsMenus, countdown);
        this.sidebar = new GameSidebar(messages.get("scoreboard.title"), round);
        this.abilities = new KitAbilities(this, config.abilities(), messages);
        this.enderChests = new EnderChests(world, config.enderChests(), this::loot);
        this.startLoot = new LootChests(config.startIsland().loot(), this::loot);
        this.islandEnderLoot = new LootChests(config.startIsland().enderChestLoot(), this::loot);
        this.swaps = new PlayerSwaps(config.swap());
        this.entrance = new LobbyEntrance(round, countdown, hotbar, () -> Optional.of(lobbySpawn),
                () -> Optional.of(isIngame() ? world.spectatorSpawn() : lobbySpawn),
                OptionalInt.of(config.countdowns().full()), this::welcome);
        if (!world.ready()) {
            world.whenReady(plugin, this::worldReady, () -> plugin.abandon("the EnderGames world did not get ready"));
        }
    }

    public GamePhase phase() {
        return round.phase();
    }

    public boolean isLobby() {
        return phase() == GamePhase.LOBBY;
    }

    public boolean isIngame() {
        return phase() == GamePhase.INGAME;
    }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return countdown;
    }

    public LobbyHotbar hotbar() {
        return hotbar;
    }

    public KitAbilities abilities() {
        return abilities;
    }

    public RoundWorld world() {
        return world;
    }

    /** Nobody is hurt while the players stand frozen, during the protection time and once the round is over. */
    public boolean peaceful() {
        return frozen || protection || phase() == GamePhase.ENDING;
    }

    public boolean frozen() {
        return frozen;
    }

    public boolean isPlaying(Player player) {
        return round.isPlaying(player);
    }

    @Override
    public Optional<Kit> activeKit(Player player) {
        return isIngame() && round.isPlaying(player) ? Optional.of(kits.kit(player)) : Optional.empty();
    }

    @Override
    public List<Player> fighting() {
        return round.players();
    }

    @Override
    public void join(Player player) {
        entrance.admit(player);
        refreshAll();
    }

    private void welcome(Player player) {
        kits.restore(player);
        if (!world.ready()) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("lobby.world-loading"));
        }
    }


    @Override
    public void quit(Player player) {
        round.dieOnQuit(player);
        leave(player);
    }

    private void leave(Player player) {
        boolean wasPlaying = round.leave(player);
        kits.forget(player);
        abilities.forget(player);
        refreshAll();
        if (wasPlaying) {
            checkWinner(true);
        }
    }

    @Override
    public void vanished(Player player) {
        if (isIngame() && round.isPlaying(player)) {
            leave(player);
            round.watch(player);
        }
    }

    /**
     * A countdown that ran out while the world was loading runs down from countdown.start now, even below players.min
     * after /start.
     */
    private void worldReady() {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("lobby.world-ready"));
        if (startWhenReady && isLobby() && round.playerCount() >= LobbyCountdown.ROUND_MINIMUM) {
            countdown.shorten(startSeconds);
        }
        startWhenReady = false;
        refreshAll();
    }

    private void start() {
        if (!world.ready()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("lobby.world-loading"));
            startWhenReady = true;
            countdown.start();
            return;
        }
        round.enter(GamePhase.INGAME);
        var players = round.players();
        var island = world.startIsland().orElseThrow();
        var spawns = island.spawns(players.size());
        island.placeEnderChests(players.size());
        for (int i = 0; i < players.size(); i++) {
            var player = players.get(i);
            PlayerReset.reset(player, GameMode.SURVIVAL);
            config.combat().apply(player);
            player.teleport(spawns.get(i));
            kits.kit(player).equip(player, messages);
            var localized = PaperLanguage.messages(messages, player);
            player.sendMessage(localized.get("round.kit", Placeholder.component("kit", kitName(localized, kits.kit(player)))));
        }
        round.spectators().forEach(spectator -> spectator.teleport(world.spectatorSpawn()));
        enderChests.spawn(config.enderChests().countFor(players.size()));
        chestTask = Bukkit.getScheduler().runTaskTimer(plugin, enderChests::tick, TICKS_PER_SECOND, TICKS_PER_SECOND);
        frozen = true;
        protection = true;
        refreshAll();
        round.timer(RoundStart.freeze(plugin, config.countdowns().freeze(), round::players, viewer -> PaperLanguage.messages(messages, viewer).get("round.subtitle"), () -> {
            frozen = false;
            startProtection();
        }));
    }

    private void startProtection() {
        int seconds = config.countdowns().protection();
        announceProtection(seconds);
        protectionTimer = round.clock(new TimerBar(messages, "timer.protection", seconds), remaining -> {
            if (PROTECTION_ANNOUNCEMENTS.contains(remaining)) {
                announceProtection(remaining);
            }
            if (remaining == ISLAND_WARNING) {
                PaperLanguage.broadcast(language -> messages.forLanguage(language).get("start-island.warning", Formatter.number("seconds", ISLAND_WARNING)));
            }
            if (round.clockOnSidebar()) {
                refreshAll();
            }
        }, () -> {
            protection = false;
            crumbleStartIsland();
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("protection.over"));
            round.players().forEach(player -> {
                Sounds.PVP_ENABLED.play(player);
                BlockcraftApi.get().notifications().important(player, PaperLanguage.messages(messages, player).get("protection.fight"));
            });
            startFight();
        });
    }

    /** Whoever still stands on the island when it goes floats down instead of falling to their death. */
    private void crumbleStartIsland() {
        world.startIsland().ifPresent(island -> round.players().stream()
                .filter(player -> island.carries(player.getLocation()))
                .forEach(player -> {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
                    player.sendMessage(PaperLanguage.messages(messages, player).get("start-island.floating"));
                }));
        world.crumbleStartIsland();
        startLoot.clear();
        islandEnderLoot.clear();
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("start-island.crumbled"));
    }

    /** The loot of the start chest at {@code block}, rolled the first time anyone opens it. */
    public Optional<Inventory> openStartChest(Player player, Block block) {
        if (!isIngame() || !round.isPlaying(player) || !isStartChest(block)) {
            return Optional.empty();
        }
        return Optional.of(startLoot.open(block.getLocation()));
    }

    public boolean isStartChest(Block block) {
        return world.startIsland().filter(island -> island.chests().contains(block)).isPresent();
    }

    private void announceProtection(int seconds) {
        if (seconds > 0) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get(seconds == 1 ? "protection.ends-in-second" : "protection.ends-in",
                    Formatter.number("seconds", seconds)));
        }
    }

    private void startFight() {
        int seconds = config.countdowns().round();
        int shrinkAfter = config.world().shrinkAfter();
        fightTimer = round.clock(new TimerBar(messages, "timer.round", seconds), remaining -> {
            int elapsed = seconds - remaining;
            if (elapsed == config.countdowns().trackerAfter()) {
                round.handOutTrackers(config.countdowns().trackerAfter() / SECONDS_PER_MINUTE, this::tracker);
            }
            if (elapsed == shrinkAfter && shrinkAfter < seconds) {
                shrinkBorder(remaining);
            }
            swaps.tick(round.players()).ifPresent(this::announceSwap);
            round.announceEnd(remaining);
            if (round.clockOnSidebar()) {
                refreshAll();
            }
        }, () -> {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.draw"));
            endRound();
        });
    }

    private void shrinkBorder(int remaining) {
        world.world().getWorldBorder().changeSize(config.world().finalRadius() * 2.0, remaining * TICKS_PER_SECOND);
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("border.shrinking", Formatter.number("radius", config.world().finalRadius())));
        round.players().forEach(Sounds.NOTIFY::play);
    }

    private void announceSwap(SwapPairs<Player> swap) {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get("swap.broadcast", Placeholder.unparsed("first", swap.first().getName()),
                Placeholder.unparsed("second", swap.second().getName())));
        for (var pair : List.of(List.of(swap.first(), swap.second()), List.of(swap.second(), swap.first()))) {
            BlockcraftApi.get().notifications().important(pair.getFirst(), PaperLanguage.messages(messages, pair.getFirst()).get("swap.you",
                    Placeholder.unparsed("player", pair.getLast().getName())));
            abilities.swapped(pair.getFirst());
        }
    }

    public Optional<Inventory> openEnderChest(Player player, Block block) {
        if (!isIngame() || !round.isPlaying(player)) {
            return Optional.empty();
        }
        if (isIslandEnderChest(block)) {
            return Optional.of(islandEnderLoot.open(block.getLocation()));
        }
        return enderChests.open(block);
    }

    public boolean isEnderChest(Block block) {
        return isIngame() && (enderChests.isRoamer(block) || isIslandEnderChest(block));
    }

    private boolean isIslandEnderChest(Block block) {
        return world.startIsland().filter(island -> island.enderChests().contains(block)).isPresent();
    }

    /** An ender chest on the start island goes once {@code closer} leaves its loot empty. */
    public void lootClosed(Player closer, Inventory loot) {
        if (!loot.isEmpty()) {
            return;
        }
        world.startIsland().ifPresent(island -> island.enderChests().stream()
                .filter(block -> !islandEnderLoot.isFresh(block.getLocation()) && islandEnderLoot.open(block.getLocation()) == loot)
                .findFirst()
                .ifPresent(block -> {
                    island.removeEnderChest(block);
                    loot.getViewers().stream().filter(viewer -> viewer != closer).toList().forEach(HumanEntity::closeInventory);
                }));
    }

    public void death(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        event.deathMessage(null);
        if (!isIngame() || !round.isPlaying(victim)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
        event.setDroppedExp(victim.calculateTotalExperiencePoints());
        var death = summary.resolveDeath(event);
        death.broadcast();
        death.killer().ifPresent(killer -> summary.awardKill(killer, victim, Defeat.OUT));
        summary.death(victim);
        round.eliminate(victim);
        abilities.forget(victim);
        boolean quit = round.quitting(victim);
        Tasks.later(plugin, 1L, () -> checkWinner(quit));
        round.respawn(victim, 1L);
        refreshAll();
    }

    public void respawn(PlayerRespawnEvent event) {
        event.setRespawnLocation(isLobby() ? lobbySpawn : world.spectatorSpawn());
    }

    /**
     * A death asks a tick later, so that everyone dying in the same tick is out first, and before the respawn, so that
     * the dead respawn into the ended round; when nobody is left, the round is a draw.
     */
    private void checkWinner(boolean opponentLeft) {
        if (!isIngame() || round.playerCount() > 1) {
            return;
        }
        var winners = round.players();
        winners.forEach(summary::awardWin);
        winners.stream().findFirst().ifPresentOrElse(
                winner -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get(opponentLeft ? "round.winner-left" : "round.winner",
                        Placeholder.component("player", winner.displayName()))),
                () -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.no-survivor")));
        endRound();
    }

    private void endRound() {
        frozen = false;
        protection = false;
        if (chestTask != null) {
            chestTask.cancel();
        }
        enderChests.clear();
        abilities.reset();
        round.players().forEach(player -> player.setAllowFlight(false));
        if (round.end()) {
            world.release();
            if (round.playsOn()) {
                generateNextWorld.run();
            }
        }
        refreshAll();
    }

    @Override
    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    private void show(Player player) {
        var localized = PaperLanguage.messages(messages, player);
        var icons = GameSidebar.icons(player);
        var map = localized.get("scoreboard.map");
        var kitSection = new GameSidebar.Section(localized.get("scoreboard.kit", icons), GameSidebar.value(kitName(localized, kits.kit(player))));
        switch (phase()) {
            case LOBBY -> sidebar.lobby(player, config.maxPlayers(), map, List.of(kitSection,
                    new GameSidebar.Section(localized.get("scoreboard.world", icons),
                            GameSidebar.value(localized.get(world.ready() ? "scoreboard.world-ready" : "scoreboard.world-loading")))));
            case INGAME -> sidebar.round(player, config.maxPlayers(), secondsLeft(), map, round.isPlaying(player)
                    ? List.of(kitSection, new GameSidebar.Section(localized.get("scoreboard.kills", icons),
                            GameSidebar.value(Component.text(summary.kills(player)))))
                    : List.of());
            case ENDING -> sidebar.end(player, summary.winnerNames().stream().<Component>map(Component::text).toList());
        }
    }

    /** Without boss bars the sidebar tells the time: the protection's while it lasts, then the fight's. */
    private int secondsLeft() {
        if (fightTimer != null) {
            return fightTimer.remaining();
        }
        if (protectionTimer != null) {
            return protectionTimer.remaining();
        }
        return config.countdowns().protection();
    }

    private static Component kitName(Messages messages, Kit kit) {
        return messages.get("kit." + kit.key() + ".name");
    }

    private ItemStack tracker(Player player) {
        var localized = PaperLanguage.messages(messages, player);
        return PackModel.ENDERGAMES_TRACKER.item().name(localized.get("item.tracker.name")).lore(localized.get("item.tracker.lore")).build();
    }

    /** Potions in the ender chests heal when drunk and harm when thrown; everything else is the plain item. */
    private ItemStack loot(LootTable.Entry entry) {
        var item = ItemStack.of(entry.material(), entry.amount());
        if (item.getItemMeta() instanceof PotionMeta potion) {
            potion.setBasePotionType(entry.material() == Material.SPLASH_POTION ? PotionType.HARMING : PotionType.HEALING);
            item.setItemMeta(potion);
        }
        return item;
    }

    @Override
    public void close() {
        countdown.cancel();
        if (chestTask != null) {
            chestTask.cancel();
        }
        round.stop();
    }
}
