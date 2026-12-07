package me.blockcraft.zombies.game;

import me.blockcraft.api.display.LocalizedText;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.world.WaitingLobby;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.presentation.HitMarker;
import me.blockcraft.api.presentation.HitMarkers;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Countdown;
import me.blockcraft.api.settings.LocalizedBossBar;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.zombies.arena.ArenaChoice;
import me.blockcraft.zombies.arena.ArenaMap;
import me.blockcraft.zombies.arena.StationKind;
import me.blockcraft.zombies.config.RunRules;
import me.blockcraft.zombies.config.ZombiesConfig;
import me.blockcraft.zombies.menu.GuideDialog;
import me.blockcraft.zombies.menu.StationMenu;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class ZombiesGame implements RoundHost.Game {

    private enum Phase { LOBBY, WAVE, INTERMISSION, ENDING }
    private enum Outcome { WON, QUEST, WIPED, TIMED_OUT, ABANDONED }
    public enum Powerup {
        MAX_AMMO, DOUBLE_GOLD, INSTANT_KILL, GRENADES;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
    private record Drop(Item item, Powerup kind, int expires) { }

    private static final BlockData CEILING = Material.BARRIER.createBlockData();
    private static final Title.Times TITLE_TIMES = Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400));
    private final Plugin plugin;
    private final ZombiesConfig config;
    private final BossBook bosses;
    private final Messages messages;
    private final ArenaChoice maps;
    private final int voteClosesAt;
    private ArenaMap arena;
    private final Round round;
    private final RoundSummary summary;
    private final LobbyCountdown lobbyCountdown;
    private final LobbyHotbar lobbyHotbar;
    private final LobbyEntrance entrance;
    private final GameSidebar sidebar;
    private final Weapons weapons;
    private final Enemies enemies;
    private final ArenaEffects effects;
    private final ZombiesPresentation presentation;
    private final HitMarkers hitMarkers;
    private final Notes notes;
    private final WaveEvents events;
    private final MysteryBox mysteryBox;
    private final WeaponRacks racks;
    private final Burrower burrower;
    private final DifficultyVote difficultyVote;
    private final BoonPicks boonPicks = new BoonPicks(this);
    private final Grenades grenades = new Grenades(this);
    private final DebugControls debug = new DebugControls(this);
    private final WindowSeals windowSeals;
    private final Map<UUID, Survivor> survivors = new LinkedHashMap<>();
    private final Map<UUID, Location> downed = new HashMap<>();
    private final Map<UUID, TextDisplay> corpses = new HashMap<>();
    private final Map<UUID, Integer> lastHurt = new HashMap<>();
    private final Map<UUID, Integer> protectedUntil = new HashMap<>();
    private final Map<UUID, Integer> repaired = new HashMap<>();
    private final Map<UUID, Drop> drops = new HashMap<>();
    private final Set<UUID> reviving = new HashSet<>();
    private Phase phase = Phase.LOBBY;
    private Countdown clock;
    private TimerBar timerBar;
    private LocalizedBossBar waveBar;
    private int tick;
    private int wave;
    private int teamSize;
    private int waveTotal;
    private int doubleGoldUntil;
    private int powerupsThisWave;
    private int nextDropTick;
    private final Deque<Powerup> powerupBag = new ArrayDeque<>();
    private int instantKillUntil;
    private boolean powered;
    private Difficulty difficulty = Difficulty.NORMAL;
    private String situation = "";
    private RunRules rules = RunRules.NONE;
    private int startedTick;
    private int startingTeam;
    private Optional<ChamberQuest> quest = Optional.empty();
    private int questWonAt;

    /**
     * The round's map loads {@code voteClosesAt} seconds before the start, when the vote among several closes. Its bosses
     * fight as {@code bosses} says when they come, which the plugin keeps across rounds.
     */
    public ZombiesGame(Plugin plugin, GameConfig gameConfig, ZombiesConfig config, BossBook bosses, Messages messages,
                       ArenaChoice maps, int voteClosesAt, StatsRepository stats, StatsMenus statsMenus) {
        this.plugin = plugin;
        this.config = config;
        this.bosses = bosses;
        this.messages = messages;
        this.maps = maps;
        this.voteClosesAt = voteClosesAt;
        this.arena = maps.main();
        this.summary = new RoundSummary(plugin, messages, new RoundSummary.Rewards(config.killCoins(), config.winCoins()), stats);
        this.round = new Round(plugin, new Arena(messages, Sounds.JOIN), summary, config.maxPlayers(), gameConfig);
        round.playArea(arena.world(), arena.bounds());
        this.lobbyCountdown = new LobbyCountdown(plugin, round, gameConfig, 1, this::lobbySecond, this::begin);
        this.notes = new Notes(messages, this::arena, config.noteCoins());
        this.difficultyVote = new DifficultyVote(messages);
        this.lobbyHotbar = new LobbyHotbar(plugin,
                List.of(new LobbyHotbar.Choice(MenuIcon.ZOMBIES, viewer -> PaperLanguage.messages(messages, viewer).get("guide.item"), player -> new GuideDialog(messages).show(player, notes.pages(player))),
                        maps.vote().hotbarChoice(this::isLobby), difficultyVote.hotbarChoice(this::isLobby)),
                statsMenus, lobbyCountdown);
        this.entrance = new LobbyEntrance(round, lobbyCountdown, lobbyHotbar, () -> Optional.of(lobbySpawn()),
                () -> Optional.of(isLobby() ? lobbySpawn() : arena.point("spectator")), OptionalInt.empty(), player -> { });
        this.sidebar = new GameSidebar(messages.get("scoreboard.title"), round);
        this.weapons = new Weapons(this);
        this.enemies = new Enemies(this);
        this.effects = new ArenaEffects(plugin, this::arena);
        this.presentation = new ZombiesPresentation(this, plugin, config.presentation());
        this.hitMarkers = new HitMarkers(config.presentation().hitMarkerTicks(), HitMarker.Size.HALF);
        this.events = new WaveEvents(this, effects, config.events());
        this.mysteryBox = new MysteryBox(this);
        this.racks = new WeaponRacks(this::arena, config.armory(), config.forSale());
        this.burrower = new Burrower(this, config.burrower());
        this.windowSeals = new WindowSeals(plugin, this::arena);
        ChamberQuest.check(config.quest());
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
        arena.labels(messages, this::buysArmor);
    }

    public ZombiesConfig config() { return config; }
    BossBook bosses() { return bosses; }
    public RunRules rules() { return rules; }
    public Grenades grenades() { return grenades; }
    public Messages messages() { return messages; }

    public Messages messages(Player player) {
        return PaperLanguage.messages(messages, player);
    }
    public ArenaMap arena() { return arena; }
    public Location lobbySpawn() {
        return BlockcraftApi.get().waitingLobby().map(WaitingLobby::spawn)
                .orElseGet(() -> maps.main().point("lobby"));
    }
    @Override
    public LobbyCountdown lobbyCountdown() { return lobbyCountdown; }
    public LobbyHotbar lobbyHotbar() { return lobbyHotbar; }
    public Weapons weapons() { return weapons; }
    public Enemies enemies() { return enemies; }
    public Notes notes() { return notes; }
    ZombiesPresentation presentation() { return presentation; }
    HitMarkers hitMarkers() { return hitMarkers; }
    public MysteryBox mysteryBox() { return mysteryBox; }
    public Survivor survivor(Player player) { return survivors.get(player.getUniqueId()); }
    public boolean isLobby() { return phase == Phase.LOBBY; }
    public boolean inWave() { return phase == Phase.WAVE; }
    public boolean running() { return phase == Phase.WAVE || phase == Phase.INTERMISSION; }
    public boolean powerBought() { return powered; }
    public boolean powered() { return powered && !events.powerOut(); }
    public boolean instantKill() { return tick < instantKillUntil; }
    public int teamSize() { return teamSize; }
    public int tickNumber() { return tick; }
    public DebugControls debug() { return debug; }
    public WindowSeals windowSeals() { return windowSeals; }
    int wave() { return wave; }
    Difficulty difficulty() { return difficulty; }
    String situation() { return situation; }
    WaveEvents events() { return events; }
    BoonPicks boonPicks() { return boonPicks; }
    Optional<ChamberQuest> quest() { return quest; }

    public boolean fighting(Player player) {
        var survivor = survivor(player);
        return running() && survivor != null && survivor.fighting() && round.isPlaying(player) && player.getWorld().equals(arena.world());
    }

    public List<Player> fighters() {
        return round.players().stream().filter(this::fighting).toList();
    }

    /** Whether a pouncer holds the player, or they sneak to repair a window or the lift, revive a teammate or fix the generator. */
    boolean busy(Player player) {
        return enemies.abilities().pinned(player) || player.isSneaking() && (reviving.contains(player.getUniqueId()) || events.holding(player)
                || quest.filter(each -> each.holding(player)).isPresent()
                || arena.activeWindows().stream().anyMatch(window -> player.getLocation().distanceSquared(window.entry()) <= 9));
    }

    /** Fails the bought power as the outage event does, unless another event is running; whether it did. */
    boolean cutPower() {
        return powered() && events.cutPower();
    }

    public boolean downed(Player player) {
        var survivor = survivor(player);
        return running() && survivor != null && survivor.life() == Survivor.Life.DOWNED;
    }

    @Override
    public void join(Player player) {
        entrance.admit(player);
        refreshSidebar();
    }

    @Override
    public void refreshAll() {
        refreshSidebar();
        if (running()) {
            round.players().stream().filter(player -> survivor(player) != null).forEach(weapons::render);
        }
    }

    @Override
    public void quit(Player player) {
        presentation.forget(player);
        hitMarkers.forget(player);
        maps.vote().withdraw(player);
        difficultyVote.withdraw(player);
        boonPicks.forget(player);
        debug.forget(player);
        var survivor = survivors.remove(player.getUniqueId());
        boolean participated = survivor != null;
        notes.forget(player);
        removeCorpse(player.getUniqueId());
        lastHurt.remove(player.getUniqueId());
        protectedUntil.remove(player.getUniqueId());
        repaired.remove(player.getUniqueId());
        round.leave(player, !player.isDead() && (survivor == null || survivor.life() != Survivor.Life.OUT));
        if (running() && participated && fighters().isEmpty()) {
            finish(Outcome.ABANDONED);
        }
        refreshSidebar();
    }

    @Override
    public void vanished(Player player) {
        if (running() && survivor(player) != null) {
            quit(player);
            round.watch(player);
        }
    }

    private void lobbySecond(int remaining) {
        if (remaining > voteClosesAt) {
            return;
        }
        boolean closes = !maps.decided();
        maps.decide();
        if (closes) {
            round.players().forEach(lobbyHotbar::refreshChoices);
            refreshSidebar();
        }
    }

    private void begin() {
        if (maps.copying()) {
            broadcast("vote.preparing");
            lobbyCountdown.retry();
            return;
        }
        play(maps.prepared());
        quest = arena.quest().map(spots -> new ChamberQuest(this, spots, config.quest(), plugin.getSLF4JLogger()));
        difficulty = debug.difficulty().orElseGet(difficultyVote::decide);
        var situations = List.copyOf(config.situations().keySet());
        situation = debug.situation().orElseGet(() -> situations.get(ThreadLocalRandom.current().nextInt(situations.size())));
        rules = config.difficulties().get(difficulty).and(config.situations().get(situation));
        round.enter(GamePhase.INGAME);
        phase = Phase.INTERMISSION;
        teamSize = round.playerCount();
        startedTick = tick;
        startingTeam = teamSize;
        RoundStart.go(round.players());
        windowSeals.start();
        for (var player : round.players()) {
            PlayerReset.reset(player, GameMode.ADVENTURE);
            player.teleport(arena.point("spawn"));
            survivors.put(player.getUniqueId(), new Survivor(config.startingGold()));
            weapons.give(player, Weapon.PISTOL);
            protectedUntil.put(player.getUniqueId(), tick + config.protectionTicks());
        }
        round.spectators().forEach(player -> player.teleport(arena.point("spectator")));
        racks.show(tick);
        mysteryBox.showFrames();
        broadcast("game.started", Formatter.number("players", teamSize), Formatter.number("waves", config.waves().total()));
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            var run = TagResolver.resolver(Placeholder.component("difficulty", localized.get("difficulty." + difficulty.key() + ".name")),
                    Placeholder.component("situation", localized.get("situation." + situation + ".name")));
            return localized.getJoined("situation.announce", run);
        });
        PaperLanguage.broadcast(language -> messages.forLanguage(language).getJoined("situation." + situation + ".lore"));
        intermission();
    }

    private void play(ArenaMap chosen) {
        if (chosen == arena) {
            return;
        }
        arena = chosen;
        round.playArea(arena.world(), arena.bounds());
        round.map(arena.name());
        arena.labels(messages, this::buysArmor);
    }

    private void nextWave() {
        if (!running()) {
            return;
        }
        phase = Phase.WAVE;
        wave++;
        round.players().forEach(Player::closeDialog);
        boonPicks.settle();
        repaired.clear();
        teamSize = round.playerCount();
        var plan = rules.adjust(WavePlan.forSquad(wave, teamSize, config.waves()), config.waves().minimumSpawnTicks());
        waveTotal = plan.enemies();
        powerupsThisWave = 0;
        enemies.begin(plan);
        events.begin(plan);
        if (!events.bloodMoon()) {
            title(plan.boss() ? "wave.boss-title" : plan.hounds() ? "wave.hound-title" : "wave.title", "wave.subtitle",
                    Formatter.number("wave", wave), Formatter.number("enemies", plan.enemies()));
            effects.horn(plan.boss());
        }
        Sounds.COUNTDOWN_GO.playToAll();
        waveBar = new LocalizedBossBar(plan.boss() || events.bloodMoon() ? BossBar.Color.RED : BossBar.Color.GREEN,
                BossBar.Overlay.NOTCHED_10);
        timerBar = new TimerBar(messages, "timer.wave", config.waveSeconds());
        clock = round.clock(timerBar, remaining -> {
            if (held()) {
                clock.remaining(remaining + 1);
            }
            refreshSidebar();
        }, () -> finish(Outcome.TIMED_OUT));
    }

    /** Ends the running wave without its rewards, or the intermission, and starts wave {@code number} at once. */
    void startWave(int number) {
        if (!running()) {
            return;
        }
        if (inWave()) {
            events.end();
            burrower.reset();
            enemies.clear();
            hideWaveBar();
        }
        clock.cancel();
        timerBar.hide();
        phase = Phase.INTERMISSION;
        wave = number - 1;
        nextWave();
    }

    /**
     * While the Kammer 7 quest's lift and fight run, and after its boss fell until the run is won, the wave sends nobody,
     * ends for nobody and neither clock runs down.
     */
    boolean held() {
        return questWonAt > 0 || quest.filter(ChamberQuest::holdsRun).isPresent();
    }

    /** Enemies act and weapons fire: in a wave, and in the quest's fight, which can start in an intermission. */
    boolean combat() {
        return inWave() || held();
    }

    /**
     * The quest's boss broke out: the wave's enemies leave the arena to come again once it spawns on, and nothing that
     * waited in it strikes into the boss's entrance. The wave's event ends, since the sealed fight cannot answer it.
     */
    void pauseWave() {
        enemies.shelve();
        events.end();
        burrower.reset();
    }

    private void clearWave() {
        events.end();
        burrower.reset();
        clock.cancel();
        timerBar.hide();
        hideWaveBar();
        phase = Phase.INTERMISSION;
        for (var player : round.players()) {
            addGold(player, config.clearGold());
            summary.awardCoins(player, coins(wave * config.waveCoins()) - coins((wave - 1) * config.waveCoins()));
            if (!survivor(player).fighting()) {
                recover(player, true);
            }
        }
        broadcast("wave.cleared", Formatter.number("wave", wave), Formatter.number("gold", config.clearGold()));
        if (wave % config.boons().every() == 0 && wave < config.waves().total()) {
            round.players().stream().filter(player -> survivor(player) != null).forEach(boonPicks::offer);
        }
        if (wave >= config.waves().total()) {
            finish(Outcome.WON);
        } else {
            title("wave.cleared-title", "wave.cleared-subtitle", Formatter.number("wave", wave),
                    Formatter.number("seconds", config.intermissionSeconds()));
            Sounds.LEVEL_UP.playToAll();
            intermission();
        }
    }

    private void intermission() {
        timerBar = new TimerBar(messages, "timer.intermission", config.intermissionSeconds());
        clock = round.clock(timerBar, remaining -> {
            if (held()) {
                clock.remaining(remaining + 1);
            } else if (remaining <= 3 && remaining > 0) {
                Sounds.countdownTick(remaining);
            }
            refreshSidebar();
        }, this::nextWave);
    }

    private void tick() {
        tick++;
        if (phase != Phase.ENDING) {
            effects.tick(tick, !inWave());
            presentation.tick(tick);
        }
        if (!running()) {
            return;
        }
        if (questWonAt > 0 && tick >= questWonAt) {
            finish(Outcome.QUEST);
            return;
        }
        round.players().forEach(player -> weapons.tick(player, tick));
        mysteryBox.tick(tick);
        grenades.tick();
        racks.tick(tick);
        quest.ifPresent(each -> each.tick(tick));
        if (combat()) {
            weapons.burn(tick);
            enemies.tick(tick);
        }
        if (inWave()) {
            events.tick(tick);
            if (!held()) {
                burrower.tick(tick, wave);
            }
            if (inWave() && enemies.remaining() == 0 && !held()) {
                clearWave();
            }
        }
        if (!running()) {
            return;
        }
        if (tick % 5 == 0) {
            revives();
            drops.values().removeIf(drop -> {
                if (tick >= drop.expires() || !drop.item().isValid()) {
                    drop.item().remove();
                    return true;
                }
                return false;
            });
            hud();
        }
        if (tick % config.repairTicks() == 0) {
            repair();
        }
        if (tick % 20 == 0) {
            for (var player : fighters()) {
                if (tick - lastHurt.getOrDefault(player.getUniqueId(), 0) >= config.healthRegenTicks() * boon(player, Boon.SECOND_WIND, 1)) {
                    player.setHealth(Math.min(maxHealth(player), player.getHealth() + 1));
                }
            }
        }
    }

    public void hurt(Player player, double damage) {
        if (!vulnerable(player, damage)
                || tick - lastHurt.getOrDefault(player.getUniqueId(), -config.damageImmunityTicks()) < config.damageImmunityTicks()) {
            return;
        }
        lastHurt.put(player.getUniqueId(), tick);
        wound(player, damage);
    }

    /** Damage from burning, which unlike {@link #hurt} leaves the fighter open to the next hit. */
    public void burn(Player player, double damage) {
        if (vulnerable(player, damage)) {
            wound(player, damage);
        }
    }

    private boolean vulnerable(Player player, double damage) {
        return fighting(player) && tick >= protectedUntil.getOrDefault(player.getUniqueId(), 0) && damage > 0 && !debug.godMode(player);
    }

    private void wound(Player player, double damage) {
        player.playHurtAnimation(0);
        if (player.getHealth() > damage) {
            player.setHealth(player.getHealth() - damage);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.5f, 1);
            return;
        }
        var survivor = survivor(player);
        if (round.playerCount() == 1 && survivor.perks().remove(Perk.QUICK_REVIVE)) {
            player.setHealth(maxHealth(player) / 2);
            protectedUntil.put(player.getUniqueId(), tick + config.protectionTicks());
            player.sendMessage(PaperLanguage.messages(messages, player).get("revive.solo"));
            Sounds.HEAL.play(player);
            presentation.recovered(player);
            return;
        }
        presentation.forget(player);
        survivor.down(tick, config.bleedTicks());
        Menu.close(player);
        player.closeDialog();
        if (fighters().isEmpty()) {
            finish(Outcome.WIPED);
            return;
        }
        player.setHealth(1);
        player.setCollidable(false);
        var location = player.getLocation();
        downed.put(player.getUniqueId(), location);
        lieDown(player);
        corpses.put(player.getUniqueId(), LocalizedText.spawn(location.clone().add(0, 1.2, 0), language -> Component.empty(), display -> {
            display.setBillboard(Display.Billboard.CENTER);
            display.setPersistent(false);
            display.setSeeThrough(true);
        }));
        broadcast("revive.downed", Placeholder.unparsed("player", player.getName()), Formatter.number("seconds", config.bleedTicks() / 20));
        Sounds.NOTIFY.playToAll();
    }

    private void revives() {
        reviving.clear();
        for (var player : round.players()) {
            var survivor = survivor(player);
            if (survivor.life() != Survivor.Life.DOWNED) {
                continue;
            }
            if (survivor.bleed(tick)) {
                summary.death(player);
                removeCorpse(player.getUniqueId());
                player.setGameMode(GameMode.SPECTATOR);
                broadcast("revive.out", Placeholder.unparsed("player", player.getName()));
                continue;
            }
            var location = downed.get(player.getUniqueId());
            var helper = fighters().stream().filter(other -> other.isSneaking()
                    && other.getLocation().distanceSquared(location) <= config.reviveRadius() * config.reviveRadius()
                    && other.hasLineOfSight(player)).findFirst();
            helper.ifPresent(other -> reviving.add(other.getUniqueId()));
            int speed = helper.map(other -> survivor(other).perks().contains(Perk.QUICK_REVIVE) ? 10 : 5).orElse(0);
            if (survivor.revive(speed, config.reviveTicks())) {
                recover(player, false);
                helper.ifPresent(other -> {
                    survivor(other).helped();
                    Sounds.HEAL.play(other);
                });
                broadcast("revive.saved", Placeholder.unparsed("player", player.getName()));
                continue;
            }
            var resolvers = TagResolver.resolver(Placeholder.unparsed("player", player.getName()),
                    Formatter.number("seconds", Math.max(0, survivor.bleedAt() - tick) / 20),
                    Formatter.number("progress", (int) (100.0 * survivor.reviveProgress() / config.reviveTicks())));
            presentation.progress(location, (double) survivor.reviveProgress() / config.reviveTicks());
            var corpse = corpses.get(player.getUniqueId());
            if (corpse != null) {
                LocalizedText.update(corpse, language -> messages.forLanguage(language).get("revive.marker", resolvers));
            }
            helper.ifPresent(other -> status(other, PaperLanguage.messages(messages, other).get("revive.helping", resolvers)));
        }
    }

    private void recover(Player player, boolean respawn) {
        var location = downed.getOrDefault(player.getUniqueId(), arena.point("spawn"));
        survivor(player).recover();
        removeCorpse(player.getUniqueId());
        player.setGameMode(GameMode.ADVENTURE);
        player.setCollidable(true);
        player.teleport(respawn ? quest.flatMap(ChamberQuest::floor).orElseGet(() -> arena.point("spawn")) : location);
        applyHealth(player);
        player.setHealth(respawn ? maxHealth(player) : maxHealth(player) / 2);
        protectedUntil.put(player.getUniqueId(), tick + config.protectionTicks());
        weapons.render(player);
        Sounds.HEAL.play(player);
        if (!respawn) presentation.recovered(player);
    }

    /** Moves a fighter, or a downed one with the spot they are revived at and their marker. */
    void place(Player player, Location at) {
        var id = player.getUniqueId();
        var lying = downed.get(id);
        if (lying == null) {
            player.teleport(at);
            return;
        }
        standUp(player, lying);
        player.teleport(at);
        downed.put(id, at.clone());
        lieDown(player);
        var corpse = corpses.get(id);
        if (corpse != null) {
            LocalizedText.configure(corpse, display -> display.teleport(at.clone().add(0, 1.2, 0)));
        }
    }

    /** A player's own client decides its pose, so a ceiling only it sees makes it crawl; the fixed pose shows everyone else the same. */
    private static void lieDown(Player player) {
        player.setPose(Pose.SWIMMING, true);
        var head = player.getLocation().getBlock().getRelative(BlockFace.UP);
        if (head.isPassable()) {
            player.sendBlockChange(head.getLocation(), CEILING);
        }
    }

    private static void standUp(Player player, Location lying) {
        player.setPose(Pose.STANDING, false);
        var head = lying.getBlock().getRelative(BlockFace.UP);
        player.sendBlockChange(head.getLocation(), head.getBlockData());
    }

    private void removeCorpse(UUID id) {
        var lying = downed.remove(id);
        var player = Bukkit.getPlayer(id);
        if (lying != null && player != null) {
            standUp(player, lying);
        }
        var corpse = corpses.remove(id);
        if (corpse != null) {
            corpse.remove();
        }
    }

    private void repair() {
        for (var player : fighters()) {
            if (!player.isSneaking() || player.getNearbyEntities(3, 3, 3).stream().anyMatch(enemies::contains)) {
                continue;
            }
            for (var window : arena.activeWindows()) {
                if (player.getLocation().distanceSquared(window.entry()) > 9) {
                    continue;
                }
                var missing = arena.repair(window);
                if (missing.isPresent()) {
                    var block = missing.get();
                    int earned = Math.min(config.repairGold(), Math.max(0, config.repairLimit() - repaired.getOrDefault(player.getUniqueId(), 0)));
                    repaired.merge(player.getUniqueId(), earned, Integer::sum);
                    addGold(player, earned);
                    BlockcraftApi.get().notifications().feedback(player, PaperLanguage.messages(messages, player).get("window.repaired", Formatter.number("gold", earned)));
                    arena.world().playSound(block.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.5f, 1.2f);
                }
                break;
            }
        }
    }

    public void addGold(Player player, int gold) {
        var survivor = survivor(player);
        if (survivor != null) {
            survivor.addGold(gold * (tick < doubleGoldUntil ? 2 : 1));
        }
    }

    public void killed(Player player, Mob mob, Location location) {
        if (!running()) {
            return;
        }
        events.killed(mob, player);
        if (player == null || survivor(player) == null) {
            return;
        }
        summary.awardMobKill(player);
        addGold(player, events.killGold((int) Math.round(config.killGold() * rules.gold() * boon(player, Boon.GREEDY, 1))));
        if (survivor(player).boons().contains(Boon.SCAVENGER)) {
            weapons.held(player).ifPresent(gun -> {
                survivor(player).weapons().get(gun).restock((int) config.boons().value(Boon.SCAVENGER));
                weapons.render(player);
            });
        }
        hitMarkers.hit(player, HitMarker.KILL);
        if (powerupsThisWave < config.powerupsPerWave() && tick >= nextDropTick
                && ThreadLocalRandom.current().nextDouble() < config.dropChance() * rules.dropChance()) {
            powerupsThisWave++;
            nextDropTick = tick + config.powerupGapTicks();
            drop(nextPowerup(), location);
        }
    }

    void drop(Powerup kind, Location location) {
        var item = arena.world().dropItem(location, ItemStack.of(switch (kind) {
            case MAX_AMMO -> Material.FIREWORK_STAR;
            case DOUBLE_GOLD -> Material.GOLD_INGOT;
            case INSTANT_KILL -> Material.SKELETON_SKULL;
            case GRENADES -> Material.FIRE_CHARGE;
        }));
        LocalizedText.follow(item, language -> messages.forLanguage(language).get("powerup." + kind.key()));
        item.setGlowing(true);
        item.setPersistent(false);
        item.setVelocity(new org.bukkit.util.Vector());
        drops.put(item.getUniqueId(), new Drop(item, kind, tick + config.powerupTicks()));
    }

    private Powerup nextPowerup() {
        if (powerupBag.isEmpty()) {
            var kinds = new ArrayList<>(List.of(Powerup.values()));
            Collections.shuffle(kinds);
            powerupBag.addAll(kinds);
        }
        return powerupBag.poll();
    }

    public boolean collect(Player player, Item item) {
        var drop = drops.get(item.getUniqueId());
        if (drop == null) {
            return false;
        }
        if (fighting(player)) {
            drops.remove(item.getUniqueId());
            item.remove();
            switch (drop.kind()) {
                case MAX_AMMO -> round.players().forEach(other -> {
                    survivor(other).weapons().values().forEach(Ammo::refill);
                    weapons.render(other);
                });
                case DOUBLE_GOLD -> doubleGoldUntil = tick + config.powerupTicks();
                case INSTANT_KILL -> instantKillUntil = tick + config.powerupTicks();
                case GRENADES -> fighters().forEach(fighter -> grenades.give(fighter, config.grenades().perDrop()));
            }
            PaperLanguage.broadcast(language -> {
                var localized = messages.forLanguage(language);
                return localized.get("powerup.collected",
                        Placeholder.component("powerup", localized.get("powerup." + drop.kind().key())));
            });
            Sounds.PURCHASE.playToAll();
        }
        return true;
    }

    public void openStation(Player player, ArenaMap.Station station) {
        if (canUse(player, station) && !mysteryBox.click(player, station)) {
            new StationMenu(this, player, station).open(player, () -> canUse(player, station));
        }
    }

    public boolean canUse(Player player, ArenaMap.Station station) {
        return fighting(player) && arena.unlocked(station.room()) && player.getLocation().distanceSquared(station.location()) < 25;
    }

    public boolean purchase(Player player, ArenaMap.Station station, int price, boolean available, Runnable grant) {
        if (!canUse(player, station)) {
            return false;
        }
        if (!available) {
            feedback(player, "shop.unavailable");
            return false;
        }
        if (!survivor(player).spend(price)) {
            feedback(player, "shop.not-enough");
            return false;
        }
        grant.run();
        weapons.render(player);
        Sounds.PURCHASE.play(player);
        BlockcraftApi.get().notifications().feedback(player, PaperLanguage.messages(messages, player).get("shop.bought", Formatter.number("gold", survivor(player).gold())));
        refreshSidebar();
        return true;
    }

    public void buyDoor(Player player, ArenaMap.Door door) {
        if (!fighting(player) || arena.opened(door)) {
            return;
        }
        if (!survivor(player).spend(door.price())) {
            feedback(player, "shop.not-enough");
            return;
        }
        var reached = door.rooms().stream().filter(room -> !arena.unlocked(room)).findFirst();
        effects.openDoor(door);
        PaperLanguage.broadcast(language -> door.openedAnnouncement(messages.forLanguage(language), reached, player.getName()));
        Sounds.PURCHASE.playToAll();
    }

    public void powerOn(ArenaMap.Station generator) {
        powered = true;
        broadcast("game.powered");
        effects.powerOn(generator.location());
        powerLabel(false);
        quest.ifPresent(ChamberQuest::hook);
    }

    /** Whether the quest's lift keeps {@code player} on {@code vehicle}, their seat on the way down. */
    public boolean keepsRiding(Player player, Entity vehicle) {
        return quest.filter(each -> each.keepsRiding(player, vehicle)).isPresent();
    }

    /** A click on the quest's lift controls; whether it was one. */
    public boolean useQuest(Player player, Block block) {
        return fighting(player) && quest.filter(each -> each.click(player, block)).isPresent();
    }

    public void sneaked(Player player) {
        if (fighting(player)) {
            quest.ifPresent(each -> each.sneaked(player));
        }
    }

    /** Opens a door for nobody's gold, as the quest does. */
    void openDoor(ArenaMap.Door door) {
        effects.openDoor(door);
    }

    /** Everyone who plays the run, standing or not. */
    List<Player> team() {
        return round.players().stream().filter(player -> survivor(player) != null).toList();
    }

    /** The quest's boss fell: after {@code ticks}, which nobody can be hurt in and no wave ends, the run is won. */
    void winByQuest(int ticks) {
        questWonAt = tick + Math.max(1, ticks);
        fighters().forEach(player -> protectedUntil.put(player.getUniqueId(), questWonAt));
    }

    /** The generator's label: bought power reads as on, or as out while an outage waits for its repair. */
    public void powerLabel(boolean out) {
        arena.relabelStations(StationKind.POWER, language -> {
            var localized = messages.forLanguage(language);
            return localized.get(out ? "station.outage-label" : "station.powered-label",
                    Placeholder.component("station", localized.get("station.power")));
        });
    }

    public void teamRevive() {
        round.players().stream().filter(player -> !survivor(player).fighting()).forEach(player -> recover(player, true));
    }

    /** Back on their feet at full health, from down or out as well. */
    void heal(Player player) {
        var survivor = survivor(player);
        if (!survivor.fighting()) {
            recover(player, survivor.life() == Survivor.Life.OUT);
        }
        player.setHealth(maxHealth(player));
        player.setFireTicks(0);
        player.setFreezeTicks(0);
    }

    public boolean needsRevive() {
        return round.players().stream().anyMatch(player -> !survivor(player).fighting());
    }

    public void armor(Player player) {
        var survivor = survivor(player);
        survivor.armor(survivor.armor() + 1);
        var inventory = player.getInventory();
        boolean iron = survivor.armor() == 1;
        inventory.setBoots(unbreakable(iron ? Material.IRON_BOOTS : Material.DIAMOND_BOOTS));
        inventory.setLeggings(unbreakable(iron ? Material.IRON_LEGGINGS : Material.DIAMOND_LEGGINGS));
        inventory.setChestplate(unbreakable(iron ? Material.IRON_CHESTPLATE : Material.DIAMOND_CHESTPLATE));
        inventory.setHelmet(unbreakable(iron ? Material.IRON_HELMET : Material.DIAMOND_HELMET));
    }

    private boolean buysArmor(Player player) {
        var survivor = survivors.get(player.getUniqueId());
        return survivor == null || !survivor.armorMaxed();
    }

    private static ItemStack unbreakable(Material material) {
        var item = ItemStack.of(material);
        item.editMeta(meta -> meta.setUnbreakable(true));
        return item;
    }

    public void applyHealth(Player player) {
        Objects.requireNonNull(player.getAttribute(Attribute.MAX_HEALTH)).setBaseValue(
                20 + (survivor(player).perks().contains(Perk.EXTRA_HEALTH) ? config.extraHealth() : 0) + boon(player, Boon.TOUGH, 0));
        player.setHealth(Math.min(player.getHealth(), maxHealth(player)));
    }

    public void grantPerk(Player player, Perk perk) {
        double previousMax = maxHealth(player);
        survivor(player).perks().add(perk);
        applyHealth(player);
        player.setHealth(Math.min(maxHealth(player), player.getHealth() + maxHealth(player) - previousMax));
    }

    private static double maxHealth(Player player) {
        return Objects.requireNonNull(player.getAttribute(Attribute.MAX_HEALTH)).getValue();
    }

    public void unexpectedDeath(Player player) {
        if (running() && survivor(player) != null) {
            summary.death(player);
            survivor(player).die();
            removeCorpse(player.getUniqueId());
            if (fighters().isEmpty()) {
                finish(Outcome.WIPED);
            }
        }
    }

    private void hud() {
        for (var player : fighters()) {
            if (reviving.contains(player.getUniqueId()) || events.holding(player) || enemies.abilities().pinned(player)
                    || quest.filter(each -> each.ownsActionBar(player)).isPresent()) {
                continue;
            }
            var held = weapons.held(player);
            if (held.isEmpty()) {
                continue;
            }
            if (BlockcraftApi.get().resourcePack().applied(player)) {
                status(player, Component.empty());
                continue;
            }
            var localized = PaperLanguage.messages(messages, player);
            var ammo = survivor(player).weapons().get(held.get());
            BlockcraftApi.get().notifications().status(player, localized.get(ammo.reloading() ? "hud.reload" : "hud.weapon",
                    Placeholder.component("weapon", localized.get("weapon." + held.get().key())),
                    Formatter.number("clip", ammo.clip()), Formatter.number("reserve", ammo.reserve()),
                    Formatter.number("gold", survivor(player).gold()), Formatter.number("seconds", Math.max(0, ammo.reloadAt() - tick) / 20.0)));
        }
        for (var player : round.players()) {
            if (downed(player)) {
                status(player, PaperLanguage.messages(messages, player).get("hud.downed", Formatter.number("seconds", Math.max(0, survivor(player).bleedAt() - tick) / 20)));
            }
        }
        if (waveBar != null && inWave()) {
            var progress = Math.clamp(enemies.remaining() / (float) waveTotal, 0, 1);
            waveBar.update(progress, language -> messages.forLanguage(language).get("wave.bar", Formatter.number("wave", wave),
                    Formatter.number("remaining", enemies.remaining()), Formatter.number("total", config.waves().total())));
            waveBar.showAll();
        }
    }

    /**
     * {@code text} on the action bar, with the held gun's panel for a fighter with the pack, which the pack's text shader
     * moves into the bottom-right corner from the line's middle. The panel replaces the weapon's line; its gold stays in
     * the sidebar.
     */
    public void status(Player player, Component text) {
        BlockcraftApi.get().notifications().status(player, weaponPanel(player).map(panel -> UiFont.centredOn(text, panel)).orElse(text));
    }

    private Optional<Component> weaponPanel(Player player) {
        var survivor = survivor(player);
        if (survivor == null || downed(player) || !BlockcraftApi.get().resourcePack().applied(player)) {
            return Optional.empty();
        }
        return weapons.held(player).map(weapon -> WeaponPanel.render(weapon, survivor.weapons().get(weapon), tick));
    }

    public void refreshSidebar() {
        for (var player : Bukkit.getOnlinePlayers()) {
            var localized = PaperLanguage.messages(messages, player);
            if (isLobby()) {
                sidebar.lobby(player, config.maxPlayers(), maps.chosenName().<Component>map(Component::text)
                        .orElseGet(() -> localized.get("scoreboard.map-vote")), List.of());
            } else if (phase == Phase.ENDING) {
                sidebar.end(player, summary.winnerNames().stream().<Component>map(Component::text).toList());
            } else {
                var values = new ArrayList<Component>();
                values.add(localized.get("scoreboard.wave", Formatter.number("wave", wave), Formatter.number("total", config.waves().total())));
                values.add(localized.get("scoreboard.enemies", Formatter.number("enemies", enemies.remaining())));
                values.add(localized.get("scoreboard.run", Placeholder.component("difficulty", localized.get("difficulty." + difficulty.key() + ".short")),
                        Placeholder.component("situation", localized.get("situation." + situation + ".short"))));
                var survivor = survivor(player);
                if (survivor != null) {
                    values.add(localized.get("scoreboard.gold", Formatter.number("gold", survivor.gold())));
                    values.add(localized.get("scoreboard.state." + survivor.life().name().toLowerCase(java.util.Locale.ROOT)));
                }
                var sections = new ArrayList<GameSidebar.Section>();
                sections.add(new GameSidebar.Section(localized.get("scoreboard.squad", GameSidebar.icons(player)), values));
                events.section(player).ifPresent(sections::add);
                quest.flatMap(each -> each.section(player)).ifPresent(sections::add);
                sidebar.round(player, config.maxPlayers(), clock == null ? 0 : clock.remaining(), Component.text(arena.name()), sections);
            }
        }
    }

    public void feedback(Player player, String key) {
        BlockcraftApi.get().notifications().feedback(player, PaperLanguage.messages(messages, player).get(key));
        Sounds.MENU_DENY.play(player);
    }

    /** The console line per round is what balance work reads: who played what, how far they got, how it ended and whether /zdebug forced any of it. */
    private void finish(Outcome outcome) {
        if (!running()) {
            return;
        }
        boolean won = outcome == Outcome.WON || outcome == Outcome.QUEST;
        plugin.getSLF4JLogger().info("Round over: {}, {} players, {}, {}, wave {}/{}, {} after {} min{}", arena.name(), startingTeam,
                difficulty.key(), situation, wave, config.waves().total(), outcome.name().toLowerCase(java.util.Locale.ROOT),
                String.format(java.util.Locale.ROOT, "%.1f", (tick - startedTick) / 1200.0), debug.used() ? ", debug" : "");
        phase = Phase.ENDING;
        clearArena();
        if (!won) {
            summary.defeatedBy(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(messages.get("game.enemy-name")));
        }
        for (var player : round.players()) {
            if (!won && survivor(player).life() == Survivor.Life.DOWNED) {
                summary.death(player);
            }
            summary.note(player, PaperLanguage.messages(messages, player).get("summary.wave", Formatter.number("wave", wave), Formatter.number("total", config.waves().total())));
            summary.note(player, PaperLanguage.messages(messages, player).get("summary.revives", Formatter.number("revives", survivor(player).revives())));
            if (won) {
                summary.awardWin(player);
                summary.awardCoins(player, Math.max(0, coins(config.winCoins()) - config.winCoins()));
            }
            removeCorpse(player.getUniqueId());
            PlayerReset.reset(player, GameMode.ADVENTURE);
            player.setFreezeTicks(0);
            player.teleport(lobbySpawn());
            lobbyHotbar.giveHub(player);
        }
        broadcast(outcome == Outcome.QUEST ? "game.quest-won" : won ? "game.won" : "game.lost", Formatter.number("wave", wave));
        round.end();
        refreshSidebar();
    }

    private void clearArena() {
        debug.end();
        windowSeals.stop();
        quest.ifPresent(ChamberQuest::clear);
        events.end();
        burrower.reset();
        presentation.clear();
        hitMarkers.clear();
        enemies.clear();
        mysteryBox.clear();
        racks.clear();
        hideWaveBar();
        drops.values().forEach(drop -> drop.item().remove());
        drops.clear();
    }

    private void hideWaveBar() {
        if (waveBar != null) {
            waveBar.hideAll();
            waveBar = null;
        }
    }

    @Override
    public void close() {
        phase = Phase.ENDING;
        lobbyCountdown.cancel();
        round.stop();
        clearArena();
        List.copyOf(corpses.keySet()).forEach(this::removeCorpse);
    }

    /** The value of {@code boon} if the player has it, else {@code without}. */
    public double boon(Player player, Boon boon, double without) {
        var survivor = survivor(player);
        return survivor != null && survivor.boons().contains(boon) ? config.boons().value(boon) : without;
    }

    private int coins(int coins) {
        return (int) Math.round(coins * rules.coins());
    }

    void broadcast(String key, TagResolver... tags) {
        PaperLanguage.broadcast(language -> messages.forLanguage(language).get(key, tags));
    }

    /** Shows {@code key.title} and {@code key.subtitle} with {@code sound} to everyone and writes {@code key.announce} to chat. */
    void announce(String key, Sounds sound, TagResolver... tags) {
        Bukkit.getOnlinePlayers().forEach(player -> BlockcraftApi.get().notifications().important(player,
                Title.title(PaperLanguage.messages(messages, player).get(key + ".title", tags), PaperLanguage.messages(messages, player).get(key + ".subtitle", tags), TITLE_TIMES), sound));
        broadcast(key + ".announce", tags);
    }

    void announce(String key, Sounds sound, java.util.function.Function<Messages, TagResolver> tags) {
        for (var player : Bukkit.getOnlinePlayers()) {
            var localized = messages(player);
            var placeholders = tags.apply(localized);
            BlockcraftApi.get().notifications().important(player,
                    Title.title(localized.get(key + ".title", placeholders), localized.get(key + ".subtitle", placeholders), TITLE_TIMES), sound);
        }
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get(key + ".announce", tags.apply(localized));
        });
    }

    private void title(String title, String subtitle, TagResolver... tags) {
        Bukkit.getOnlinePlayers().forEach(player -> BlockcraftApi.get().notifications().important(player,
                Title.title(PaperLanguage.messages(messages, player).get(title, tags), PaperLanguage.messages(messages, player).get(subtitle, tags), TITLE_TIMES)));
    }
}
