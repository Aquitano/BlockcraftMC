package me.blockcraft.sternenfront.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.api.game.Arena;
import me.blockcraft.api.game.Ballot;
import me.blockcraft.api.game.Defeat;
import me.blockcraft.api.game.DeathLines;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.GameSidebar;
import me.blockcraft.api.game.LobbyCountdown;
import me.blockcraft.api.game.LobbyEntrance;
import me.blockcraft.api.game.LobbyHotbar;
import me.blockcraft.api.menu.TeamRoster;
import me.blockcraft.api.game.MapVote;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.game.Round;
import me.blockcraft.api.game.RoundHost;
import me.blockcraft.api.game.RoundScope;
import me.blockcraft.api.game.RoundStart;
import me.blockcraft.api.game.RoundSummary;
import me.blockcraft.api.game.ShotEvent;
import me.blockcraft.api.game.StatsMenus;
import me.blockcraft.api.game.StatsRepository;
import me.blockcraft.api.game.TimerBar;
import me.blockcraft.api.game.VoteMenu;
import me.blockcraft.api.item.HotbarItem;
import me.blockcraft.api.pack.HudPanel;
import me.blockcraft.api.pack.MenuIcon;
import me.blockcraft.api.pack.MenuTile;
import me.blockcraft.api.presentation.HitMarker;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.scene.Scenes;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.client.protocol.Handling;
import me.blockcraft.client.protocol.Heat;
import me.blockcraft.client.protocol.Spread;
import me.blockcraft.client.protocol.ToServer;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.sternenfront.appearance.BodyRigs;
import me.blockcraft.sternenfront.arena.FrontChoice;
import me.blockcraft.sternenfront.arena.FrontMap;
import me.blockcraft.sternenfront.analytics.CombatAnalytics;
import me.blockcraft.sternenfront.bot.BotConfig;
import me.blockcraft.sternenfront.bot.BotDifficulty;
import me.blockcraft.sternenfront.bot.Bots;
import me.blockcraft.sternenfront.combat.Combat;
import me.blockcraft.sternenfront.combat.BattleEffects;
import me.blockcraft.sternenfront.combat.CombatConfig;
import me.blockcraft.sternenfront.combat.HitPush;
import me.blockcraft.sternenfront.combat.PresentationConfig;
import me.blockcraft.sternenfront.combat.ScopeGlint;
import me.blockcraft.sternenfront.combat.Spectacle;
import me.blockcraft.sternenfront.vehicle.Speeders;
import me.blockcraft.sternenfront.vehicle.SpeederConfig;
import me.blockcraft.sternenfront.config.FeelConfig;
import me.blockcraft.sternenfront.config.SternenfrontConfig;
import me.blockcraft.sternenfront.hero.BattlePoints;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.hero.HeroAbility;
import me.blockcraft.sternenfront.hero.HeroConfig;
import me.blockcraft.sternenfront.hero.Heroes;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;
import me.blockcraft.sternenfront.reinforcement.ReinforcementConfig;
import me.blockcraft.sternenfront.reinforcement.ReinforcementUnits;
import me.blockcraft.sternenfront.hero.KillStreaks;
import me.blockcraft.sternenfront.menu.ClassMenu;
import me.blockcraft.sternenfront.menu.TeamMenu;
import me.blockcraft.sternenfront.menu.VoteScreen;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * One round of Sternenfront: the Kolonien against the Hegemonie for the map's command posts. In the lobby players
 * pick a faction and vote on the map and the bots; whom they fight as they choose on the deploy screen, which opens
 * for the round's first deployment and after every death. In the round every death costs a ticket, the faction holding
 * more posts drains the other, and the dead watch their killer, then choose a class, a hero if their battle points pay
 * for one, and a spawn while they watch from above. The relic blade appears after a while and makes whoever takes it
 * the champion until they fall. Falling tickets and passing time carry the round through its three acts.
 */
public final class SternenfrontGame implements RoundHost.Game {

    private static final int MOST_CHAINED_BONUSES = 3;

    public static final int TICKS_PER_SECOND = 20;
    private static final long RESPAWN_TICKS = 1;
    private static final float SHOT_VOLUME = 2f;
    private static final float BOT_SHOT_VOLUME = 1.5f;
    private static final float SHOT_SHIFT = 0.06f;
    private static final NamespacedKey AIM = new NamespacedKey("sternenfront", "aim");
    /**
     * The pace a sprint lost to a raised gun before the client mod ended sprints itself. A crash could save it with the
     * player, so joining still takes it off.
     */
    private static final NamespacedKey LEGACY_BRACE = new NamespacedKey("sternenfront", "brace");
    private static final float NORMAL_WALK = 0.2f;
    private static final int BANNER_TICKS = 55;
    private static final String FIELD_OBJECTIVES = "field-objectives.yml";

    private final Plugin plugin;
    private final RoundScope scope;
    private final SternenfrontConfig config;
    private final Messages messages;
    private final FrontChoice maps;
    /** How long the client shows a chat line. */
    private static final int CHAT_LINE_TICKS = 200;
    private final int voteClosesAt;
    private int startChatFadesAt;
    private FrontMap map;
    private final Location lobby;
    private final Teams teams;
    private final Loadouts loadouts;
    private final RoundSummary summary;
    private final Round round;
    private final LobbyCountdown countdown;
    private final TeamRoster<Faction> teamRoster;
    private final LobbyHotbar hotbar;
    private final LobbyEntrance entrance;
    private final GameSidebar sidebar;
    private Posts posts;
    private final WeaponHandling handling;
    private final Bolts bolts;
    private final ClientLink link;
    private final PresentationConfig presentationConfig;
    private final BattleEffects effects;
    private final DistantBattle distantBattle;
    private final Spectacle spectacle;
    private final BattleMusic music;
    private final BattleRadio radio;
    private final Bots bots;
    private final BotConfig botConfig;
    private final Ballot<BotDifficulty> botDifficultyVotes = new Ballot<>();
    private final Map<String, VoteScreen.MapArt> mapArt;
    private final Combat combat;
    private final CombatFeedback feedback;
    private final Speeders speeders;
    private final HitPush hitPush;
    private final ScopeGlint glint;
    private final SpawnSpots spawnSpots;
    private final Deployment deployment;
    private final BattleIntro intro;
    private final BattlePresentation presentation;
    private final ObjectiveHud objective;
    private final FieldObjectives fieldObjectives;
    private final Minimap minimap;
    private final Callouts callouts;
    private final KillFeed killFeed;
    private final Battlefield battlefield;
    private final SupportRewards support;
    private final CombatAnalytics analytics;
    private BotDifficulty botDifficulty;
    private final Gadgets gadgets;
    private final Heroes heroes;
    private Optional<BodyRigs> rigs = Optional.empty();
    private final ReinforcementUnits reinforcementUnits;
    private final FeelConfig feel;
    private final KillStreaks streaks;
    private final RoundTally tally = new RoundTally();
    private final Career career;
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private List<LivingEntity> combatants = List.of();
    private int combatantsAt = -1;
    /** While the round deals damage itself, which marks its own hits. */
    private boolean dealing;
    private boolean dealingHeadshot;
    private UUID selfExplosion;
    private final FieldHold hold = new FieldHold();
    private final Map<UUID, String> shownOnLeaving = new HashMap<>();
    /** Who started the round for which faction; a win counts for those of them still in it, also while away. */
    private final Map<UUID, Faction> roster = new HashMap<>();
    private final Map<UUID, Blaster> lastBolt = new HashMap<>();
    private final Set<UUID> strikesReady = new HashSet<>();
    private Reinforcements reinforcements;
    /** Each side's reinforcements when the last second ended, to warn once as they fall past a mark. */
    private final Map<Faction, Integer> ticketsBefore = new EnumMap<>(Faction.class);
    private RoundActs acts;
    /** From the assault on, who trails and which post they land next to. */
    private Optional<PriorityPost> front = Optional.empty();
    /** What the sidebar counts: bot kills too, which the round summary's stats and coins leave out on purpose. */
    private final Map<UUID, Integer> fieldKills = new HashMap<>();
    private Relic relic;
    private BukkitTask loop;
    private final Set<String> loggedFailures = new HashSet<>();
    private long tick;
    private int secondsLeft;
    private boolean dirty;
    private Optional<Faction> winner = Optional.empty();

    public SternenfrontGame(RoundScope scope, GameConfig gameConfig, SternenfrontConfig config, HeroConfig heroConfig,
                            FeelConfig feel, Messages messages, FrontChoice maps, int voteClosesAt, Location lobby,
                            Career career, StatsRepository stats, StatsMenus statsMenus) {
        this.plugin = scope;
        this.scope = scope;
        this.config = config;
        this.messages = messages;
        this.maps = maps;
        this.voteClosesAt = voteClosesAt;
        this.map = maps.main();
        this.lobby = lobby;
        this.teams = new Teams(config.playersPerTeam());
        var combatConfig = CombatConfig.from(plugin.getConfig());
        this.loadouts = new Loadouts(messages, config, heroConfig.saber(), combatConfig);
        this.summary = new RoundSummary(plugin, messages, new RoundSummary.Rewards(config.rewards().kill(), config.rewards().win()), stats);
        summary.silenceKills();
        summary.withoutDefeatTitles();
        this.round = new Round(plugin, new Arena(messages, Sounds.JOIN), summary, config.capacity(), gameConfig);
        this.botConfig = BotConfig.from(plugin.getConfig(), config.playersPerTeam());
        this.mapArt = VoteScreen.MapArt.from(plugin.getConfig().getConfigurationSection("vote.maps"));
        this.countdown = new LobbyCountdown(plugin, round, gameConfig, botConfig.enabled() ? 1 : 2, this::lobbySecond, this::start);
        this.teamRoster = TeamMenu.create(round, messages, teams, config.playersPerTeam(), this::chooseFaction);
        this.hotbar = new LobbyHotbar(plugin, List.of(
                new LobbyHotbar.Choice(MenuIcon.TEAM, player -> messages(player).get("item.faction"),
                        teamRoster::open),
                new LobbyHotbar.Choice(MenuIcon.VOTE, player -> messages(player).get("vote.item"),
                        () -> phase() == GamePhase.LOBBY && (botConfig.enabled() || maps.vote().offered()), this::openVotes)),
                Optional.of(new LobbyHotbar.Choice(MenuIcon.LOADOUT, player -> messages(player).get("item.units"), this::openUnits)),
                statsMenus, countdown);
        this.sidebar = new GameSidebar(messages.get("scoreboard.title"), round);
        this.entrance = new LobbyEntrance(round, countdown, hotbar, () -> Optional.of(lobby),
                () -> Optional.of(phase() == GamePhase.INGAME ? map.spectatorSpawn() : lobby),
                OptionalInt.of(config.fullSeconds()), player -> {
                    if (!scope.reseating()) player.sendMessage(messages(player).get("join.lobby"));
                });
        this.posts = new Posts(messages, map.posts(), config.captureSeconds());
        this.handling = WeaponHandling.from(plugin.getConfig().getConfigurationSection("combat.handling"));
        this.presentationConfig = PresentationConfig.from(plugin.getConfig());
        this.bolts = new Bolts(this);
        this.link = new ClientLink(this, ClientLink.shotRules(plugin.getConfig()));
        this.effects = new BattleEffects(this);
        this.distantBattle = new DistantBattle(this, DistantBattle.Settings.from(plugin.getConfig()));
        this.spectacle = new Spectacle(this);
        this.music = new BattleMusic(this, BattleMusic.Settings.from(plugin.getConfig()));
        this.radio = new BattleRadio(plugin, plugin.getConfig(), (player, call) -> {
            var localized = messages(player);
            var transcript = Placeholder.component("speech", localized.get(call.message()));
            player.sendMessage(call.post() < 0 ? localized.get("radio.transcript", transcript)
                    : localized.get("radio.transcript-post", transcript, posts.name(call.post(), localized)));
        });
        this.bots = new Bots(this, botConfig);
        this.gadgets = new Gadgets(this);
        var battlePoints = new BattlePoints();
        this.heroes = new Heroes(this, messages, loadouts, heroConfig, battlePoints);
        this.reinforcementUnits = new ReinforcementUnits(ReinforcementConfig.from(plugin.getConfig()), battlePoints, messages, loadouts);
        this.feel = feel;
        this.feedback = new CombatFeedback(this);
        this.combat = new Combat(this, combatConfig);
        this.speeders = new Speeders(this, SpeederConfig.from(plugin.getConfig()));
        this.hitPush = HitPush.from(plugin.getConfig());
        this.glint = new ScopeGlint(this, ScopeGlint.Settings.from(plugin.getConfig()));
        this.spawnSpots = new SpawnSpots(this);
        this.presentation = new BattlePresentation(this);
        this.objective = new ObjectiveHud(this);
        this.fieldObjectives = new FieldObjectives(this, maps.file(FIELD_OBJECTIVES));
        this.minimap = new Minimap(this, Minimap.Settings.from(plugin.getConfig()));
        this.callouts = Callouts.from(plugin.getConfig());
        this.killFeed = KillFeed.from(plugin.getConfig());
        this.deployment = new Deployment(this, spawnSpots, feel, presentation, () -> dirty = true);
        this.battlefield = new Battlefield(this, Battlefield.Rules.from(plugin.getConfig()));
        this.support = new SupportRewards(this);
        this.analytics = new CombatAnalytics(this, BundledDefaults.strict(plugin.getConfig()).flag("analytics.enabled"),
                config.regen().delaySeconds() * TICKS_PER_SECOND);
        this.botDifficulty = botConfig.difficulty();
        this.streaks = new KillStreaks(feel.orbitalStreak(), feel.botsPerStreakKill());
        this.career = career;
        this.reinforcements = new Reinforcements(config.tickets());
        this.acts = new RoundActs(config.acts(), config.tickets());
        this.relic = new Relic(this, map.relic(), Long.MAX_VALUE);
        round.playArea(map.world(), map.playArea());
        round.map(map.name());
        intro = new BattleIntro(this, IntroConfig.from(plugin.getConfig()));
    }

    public GamePhase phase() {
        return round.phase();
    }

    /** The round runs and nothing has decided it yet. */
    public boolean fighting() {
        return phase() == GamePhase.INGAME && hold.fighting();
    }

    /** The round is decided and its players hold the field until it closes. */
    public boolean holding() {
        return phase() == GamePhase.INGAME && !hold.fighting();
    }

    public FieldObjectives fieldObjectives() { return fieldObjectives; }

    @Override
    public LobbyCountdown lobbyCountdown() {
        return countdown;
    }

    public LobbyHotbar hotbar() {
        return hotbar;
    }

    public FrontMap map() {
        return map;
    }

    public Messages messages() {
        return messages;
    }

    public Messages messages(Player viewer) {
        return PaperLanguage.messages(messages, viewer);
    }

    public FeelConfig feel() {
        return feel;
    }

    public SternenfrontConfig config() {
        return config;
    }

    public Loadouts loadouts() {
        return loadouts;
    }

    public Posts posts() {
        return posts;
    }

    public Bots bots() {
        return bots;
    }

    Minimap minimap() {
        return minimap;
    }

    KillFeed killFeed() {
        return killFeed;
    }

    /** How the kill feed names a fighter: a player by name, a bot by the call sign the minimap's squad list uses. */
    private Optional<KillFeed.Named> named(LivingEntity fighter) {
        var faction = factionOf(fighter);
        if (faction.isEmpty()) {
            return Optional.empty();
        }
        var tint = HudPanel.Tint.of(faction.get().text());
        return fighter instanceof Player player ? Optional.of(new KillFeed.Named(player.getName(), tint))
                : bots.squadmate(fighter).map(mate -> new KillFeed.Named(minimap.botName(faction.get(), mate), tint));
    }

    public BattleRadio radio() {
        return radio;
    }

    public PresentationConfig presentationConfig() {
        return presentationConfig;
    }

    public BattleEffects effects() {
        return effects;
    }

    /** The plugin hands the body rigs over once they run; until then every client draws fighters as themselves. */
    public void rigs(BodyRigs bodies) {
        rigs = Optional.of(bodies);
    }

    public Optional<BodyRigs> rigs() {
        return rigs;
    }

    /** What the viewer's client draws of {@code entity}: a part of its body rig while it shows them one, else the entity. */
    public Entity drawnAs(Player viewer, Entity entity) {
        return rigs.map(bodies -> bodies.drawnAs(viewer, entity)).orElse(entity);
    }

    /** Whether BetterModel draws {@code entity}, whose own equipment then shows to nobody. */
    public boolean animated(Entity entity) {
        return rigs.filter(bodies -> bodies.animates(entity)).isPresent();
    }

    public Gadgets gadgets() {
        return gadgets;
    }

    public Optional<PriorityPost> front() {
        return front;
    }

    public Battlefield battlefield() {
        return battlefield;
    }

    public BattleIntro intro() {
        return intro;
    }

    public Deployment deployment() {
        return deployment;
    }

    public Speeders speeders() {
        return speeders;
    }

    public SupportRewards support() {
        return support;
    }

    public CombatAnalytics analytics() {
        return analytics;
    }

    public DistantBattle distantBattle() {
        return distantBattle;
    }

    public CombatFeedback feedback() {
        return feedback;
    }

    /** A deed counts for the awards even when config.yml pays nothing for it. */
    public void awardPoints(Player player, int points, CombatFeedback.Reward reward) {
        if (points > 0) {
            heroes.earn(player, points);
            feedback.earned(player, points, reward);
            tally.earned(player.getUniqueId(), points);
            dirty = true;
        }
        switch (reward) {
            case KILL -> did(player, RoundTally.Deed.KILL);
            case HEADSHOT -> did(player, RoundTally.Deed.HEADSHOT);
            case ASSIST -> did(player, RoundTally.Deed.ASSIST);
            case DEFENCE -> did(player, RoundTally.Deed.DEFENCE);
            case CAPTURE -> did(player, RoundTally.Deed.CAPTURE);
            default -> { }
        }
    }

    private void did(Player player, RoundTally.Deed deed) {
        tally.did(player.getUniqueId(), deed);
    }

    private void killBonuses(Player killer, int killPoints, boolean headshot) {
        var points = heroes.config().points();
        int chain = onField(killer) ? feedback.chained(killer) : 1;
        if (headshot) {
            awardPoints(killer, RoundTally.bonus(points.headshot(), killPoints, points.kill()), CombatFeedback.Reward.HEADSHOT);
        }
        if (chain > 1) {
            int extra = points.multikill() * Math.min(chain - 1, MOST_CHAINED_BONUSES);
            awardPoints(killer, RoundTally.bonus(extra, killPoints, points.kill()), CombatFeedback.Reward.CHAIN);
        }
    }

    public int humans(Faction faction) {
        return (int) round.players().stream().filter(player -> factionOf(player).filter(faction::equals).isPresent()).count();
    }

    /**
     * Everyone on the field, players and bots, gathered once a server tick because a dozen systems ask every tick. A
     * fighter who falls or deploys during the tick joins or leaves the list on the next.
     */
    public List<LivingEntity> combatants() {
        int now = Bukkit.getCurrentTick();
        if (now != combatantsAt) {
            var field = new ArrayList<LivingEntity>();
            round.players().stream().filter(this::onField).forEach(field::add);
            field.addAll(bots.entities());
            combatants = List.copyOf(field);
            combatantsAt = now;
        }
        return combatants;
    }

    public List<LivingEntity> targets() {
        var targets = new ArrayList<>(combatants());
        targets.addAll(speeders.entities());
        return targets;
    }

    public long tick() {
        return tick;
    }

    public Plugin plugin() {
        return plugin;
    }

    public Heroes heroes() {
        return heroes;
    }

    public ReinforcementUnits reinforcementUnits() {
        return reinforcementUnits;
    }

    public Optional<Reinforcement> reinforcementOf(Player player) {
        return fighterIfAny(player).flatMap(Fighter::reinforcement);
    }

    public Optional<Hero> heroOf(Player player) {
        return Optional.ofNullable(fighters.get(player.getUniqueId())).flatMap(Fighter::hero);
    }

    /** Only a fighter who is no hero yet takes the relic. */
    public boolean mayTakeRelic(Player player) {
        return onField(player) && heroOf(player).isEmpty();
    }

    public Optional<Faction> factionOf(Player player) {
        return teams.of(player.getUniqueId());
    }

    public Optional<Faction> factionOf(LivingEntity entity) {
        return entity instanceof Player player ? factionOf(player) : bots.faction(entity).or(() -> speeders.faction(entity));
    }

    /** The player's faction, or before they picked one, the one that would seat them now. */
    public Faction factionOrSmallest(Player player) {
        return factionOf(player).orElseGet(teams::smallest);
    }

    public boolean allies(Player one, Player other) {
        return teams.allies(one.getUniqueId(), other.getUniqueId());
    }

    public boolean isPlaying(Player player) {
        return round.isPlaying(player);
    }

    public Fighter fighter(Player player) {
        return fighters.computeIfAbsent(player.getUniqueId(), ignored -> {
            var fighter = new Fighter(config.heat(), ability -> new Charges(config.charges(ability), config.cooldownTicks(ability)));
            BlockcraftApi.get().settings().get(player, PlayerSetting.STERNENFRONT_CLASS).flatMap(CombatClass::named)
                    .ifPresent(fighter::combatClass);
            return fighter;
        });
    }

    /** The class a player lands as is the one their next round's first deploy screen marks. */
    void rememberClass(Player player, CombatClass combatClass) {
        BlockcraftApi.get().settings().set(player, PlayerSetting.STERNENFRONT_CLASS, combatClass.key());
    }

    /** A player on the field again, which the cue tells them: control is theirs. */
    void landed(Player player) {
        RoundStart.go(List.of(player));
    }

    Optional<Fighter> fighterIfAny(Player player) {
        return Optional.ofNullable(fighters.get(player.getUniqueId()));
    }

    public CombatClass combatClassOf(LivingEntity actor) {
        return actor instanceof Player player ? fighter(player).combatClass() : bots.role(actor).orElse(CombatClass.SOLDIER);
    }

    /** In the running round, alive and deployed, as opposed to choosing a spawn or watching. */
    public boolean onField(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        return !intro.running() && !Scenes.isViewing(player) && fighting()
                && round.isPlaying(player) && fighter != null && fighter.onField() && !player.isDead();
    }

    public boolean onField(LivingEntity entity) {
        return entity instanceof Player player ? onField(player)
                : fighting() && entity.isValid() && !entity.isDead() && bots.faction(entity).isPresent();
    }

    public boolean choosing(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        return !intro.running() && !Scenes.isViewing(player) && fighting() && fighter != null && !fighter.onField();
    }

    /** Whether a bolt or blast of {@code faction} can hit the player. */
    public boolean hittable(Faction faction, Player target) {
        return onField(target) && factionOf(target).filter(own -> own != faction).isPresent();
    }

    public boolean hittable(Faction faction, LivingEntity target) {
        return (onField(target) || speeders.faction(target).isPresent()) && factionOf(target).filter(own -> own != faction).isPresent();
    }

    public boolean isProtected(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        return fighter != null && fighter.isProtected(tick);
    }

    public boolean isProtected(LivingEntity entity) {
        return entity instanceof Player player ? isProtected(player) : bots.protectedFromDamage(entity);
    }

    public void endProtection(Player player) {
        Optional.ofNullable(fighters.get(player.getUniqueId())).ifPresent(Fighter::endProtection);
    }

    public void hurt(Player player) {
        Optional.ofNullable(fighters.get(player.getUniqueId())).ifPresent(fighter -> fighter.hurt(tick));
    }

    /** Whether the fall that hurts the player now is one a leap promised to spare; the promise is used up. */
    public boolean sparesFall(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter == null || !fighter.fallSafe(tick)) {
            return false;
        }
        fighter.makeFallSafeUntil(0);
        return true;
    }

    @Override
    public void join(Player player) {
        if (!scope.reseating()) {
            career.greet(player);
        }
        lowerAim(player);
        AttributeScale.remove(player, Attribute.MOVEMENT_SPEED, LEGACY_BRACE);
        // The long rifle's scope once narrowed the view by a negative walk speed, which a crash could save.
        if (player.getWalkSpeed() < 0) {
            player.setWalkSpeed(NORMAL_WALK);
        }
        boolean rejoined = round.rejoin(player);
        boolean late = !rejoined && bots.enabled() && fighting() && round.joinRunning(player);
        if (late) {
            var faction = teams.seatLate(player.getUniqueId());
            roster.put(player.getUniqueId(), faction);
            BlockcraftApi.get().tabTeams().color(player, faction.text());
        }
        if (intro.running()) {
            if (rejoined || late) {
                PlayerReset.reset(player, GameMode.ADVENTURE);
                player.setGameMode(GameMode.SPECTATOR);
                player.setInvulnerable(true);
                player.teleport(map.overview());
                player.sendMessage(messages(player).get("intro.rejoining"));
            } else {
                entrance.admit(player);
            }
            refreshAll();
            return;
        }
        if (rejoined) {
            teams.of(player.getUniqueId()).ifPresent(faction -> BlockcraftApi.get().tabTeams().color(player, faction.text()));
            if (player.isDead()) {
                round.respawn(player, RESPAWN_TICKS);
            } else {
                player.teleport(map.overview());
                if (fighting()) {
                    deployment.rejoined(player);
                }
            }
        } else if (late) {
            deployment.beginFirst(player);
            bots.fill();
        } else {
            entrance.admit(player);
        }
        if (phase() == GamePhase.INGAME) {
            objective.show(player);
        }
        heroes.showBars(player);
        heroes.sabers().refresh(player);
        fighters.forEach((id, fighter) -> {
            var other = Bukkit.getPlayer(id);
            if (other != null && !other.equals(player) && phase() == GamePhase.INGAME && !fighter.onField()) {
                player.hidePlayer(plugin, other);
            }
        });
        if (hold.stage() instanceof FieldHold.Holding(var decision, var closesAt)) {
            player.getInventory().clear();
            showHold(player, decision.end(), closesAt - tick);
        }
        refreshAll();
    }

    @Override
    public void quit(Player player) {
        link.quit(player);
        if (onField(player)) {
            player.setHealth(0);
        }
        BlockcraftApi.get().visuals().clearAccent(player);
        presentation.cancel(player);
        intro.cancel(player);
        music.forget(player);
        radio.forget(player);
        botDifficultyVotes.withdraw(player.getUniqueId());
        maps.vote().withdraw(player);
        standDown(player);
        deployment.forget(player);
        minimap.forget(player);
        killFeed.forget(player.getUniqueId());
        speeders.forget(player.getUniqueId());
        if (holding()) {
            shownName(player).ifPresentOrElse(name -> shownOnLeaving.put(player.getUniqueId(), name),
                    () -> shownOnLeaving.remove(player.getUniqueId()));
            if (round.isPlaying(player)) {
                leaveDecided(player);
                return;
            }
        }
        if (round.stepOut(player, this::forfeited)) {
            refreshAll();
            return;
        }
        leave(player);
    }

    /** Whoever leaves a decided round keeps their seat, score and share of the result until it closes. */
    private void leaveDecided(Player player) {
        int staying = (int) round.players().stream().filter(other -> !other.equals(player)).count();
        round.arena().farewell(player, staying, config.capacity());
        Optional.ofNullable(fighters.get(player.getUniqueId())).ifPresent(fighter -> link.forget(player, fighter));
        heroes.forget(player);
        refreshAll();
    }

    private void standDown(Player player) {
        combat.forget(player);
        feedback.forget(player);
        support.forget(player);
        strikesReady.remove(player.getUniqueId());
        gadgets.release(player);
        player.leaveVehicle();
        fallen(player, Optional.empty());
        lowerAim(player);
    }

    private void forfeited(UUID player) {
        roster.remove(player);
        fighters.remove(player);
        var faction = teams.leave(player);
        if (!bots.enabled() && faction.isPresent() && teams.members(faction.get()).isEmpty()) {
            endRound(Optional.of(faction.get().enemy()), RoundEnd.Cause.DESERTED);
        }
        endIfAbandoned();
        refreshAll();
    }

    /** With bots fighting on, a round that nobody plays in or may still rejoin ends without a winner. */
    private void endIfAbandoned() {
        if (bots.enabled() && roster.isEmpty()) {
            endRound(Optional.empty(), RoundEnd.Cause.ABANDONED);
        }
    }

    private void leave(Player player) {
        BlockcraftApi.get().visuals().clearAccent(player);
        presentation.cancel(player);
        feedback.forget(player);
        boolean wasPlaying = round.leave(player, !holding() && !player.isDead());
        teams.leave(player.getUniqueId());
        var fighter = fighters.remove(player.getUniqueId());
        if (fighter != null) {
            link.forget(player, fighter);
        }
        heroes.forget(player);
        BlockcraftApi.get().tabTeams().clearColor(player);
        if (phase() == GamePhase.INGAME && wasPlaying) {
            roster.remove(player.getUniqueId());
            Arrays.stream(Faction.values()).filter(faction -> !bots.enabled() && teams.members(faction).isEmpty()).findFirst()
                    .ifPresent(faction -> endRound(Optional.of(faction.enemy()), RoundEnd.Cause.DESERTED));
            endIfAbandoned();
        }
        if (phase() == GamePhase.LOBBY) teamRoster.refresh();
        refreshAll();
    }

    @Override
    public void vanished(Player player) {
        if (phase() == GamePhase.INGAME && round.isPlaying(player)) {
            standDown(player);
            deployment.reveal(player);
            leave(player);
            // Leaving as the last player can close the round at once, which already sent them back to the lobby.
            if (phase() == GamePhase.INGAME) {
                round.watch(player);
            }
        } else if (phase() == GamePhase.LOBBY) {
            teams.leave(player.getUniqueId());
            BlockcraftApi.get().tabTeams().clearColor(player);
            teamRoster.refresh();
            refreshAll();
        }
    }

    public void chooseFaction(Player player, Faction faction) {
        if (phase() != GamePhase.LOBBY || !round.isPlaying(player)) {
            return;
        }
        switch (teams.join(player.getUniqueId(), faction)) {
            case ALREADY -> player.sendMessage(messages(player).get("faction.already"));
            case FULL -> {
                teamRoster.seatTaken(player);
                player.sendMessage(messages(player).get("faction.full"));
                Sounds.MENU_DENY.play(player);
            }
            case JOINED -> {
                Sounds.EQUIP.play(player);
                BlockcraftApi.get().tabTeams().color(player, faction.text());
                loadouts.dressForLobby(player, faction);
                player.sendMessage(messages(player).get("faction.joined", factionName(faction, messages(player))));
                teamRoster.refresh();
                refreshAll();
            }
        }
    }

    /**
     * The lobby's look at the roles. A card only shows its role; the viewer's own button makes the shown one the class the
     * first deploy screen marks.
     */
    private void openUnits(Player player) {
        var faction = factionOrSmallest(player);
        var fighter = fighter(player);
        var shown = fighter.preview();
        new ClassMenu(messages(player), loadouts.forViewer(player), config, faction, factionOf(player).isPresent(), shown, fighter.combatClass(),
                fighter.classBlaster(faction, shown), (viewer, role) -> fighter(viewer).preview(role), this::chooseClass,
                viewer -> cycleWeapon(viewer, shown), this::openUnits).open(player);
    }

    /** The lobby's one vote, on the bots' strength where bots fight and on the map. */
    private void openVotes(Player player) {
        if (phase() != GamePhase.LOBBY || !round.isPlaying(player)) {
            VoteMenu.closed(player, messages);
            return;
        }
        new VoteScreen(messages(player), Optional.of(botShelf(player)).filter(ignored -> bots.enabled()), mapShelf(player)).open(player);
    }

    private VoteScreen.Shelf botShelf(Player player) {
        var localized = messages(player);
        var cards = Arrays.stream(BotDifficulty.values()).map(difficulty -> {
            var details = localized.getLines("bot.difficulty." + difficulty.key() + ".lore");
            var name = localized.get("bot.difficulty." + difficulty.key() + ".name");
            return new VoteScreen.Card(Optional.of(difficulty.key()), MenuTile.valueOf("STERNENFRONT_BOTS_" + difficulty.name()),
                    difficulty.icon(), name, PlainTextComponentSerializer.plainText().serialize(name), details,
                    botDifficultyVotes.votes(Optional.of(difficulty)));
        }).toList();
        boolean voted = cards.stream().anyMatch(card -> card.votes() > 0);
        return new VoteScreen.Shelf(plain(localized, "vote.screen.bots"), cards,
                botDifficultyVotes.choiceOf(player.getUniqueId()).map(choice -> choice.map(BotDifficulty::key)),
                voted ? Optional.empty() : Optional.of(Optional.of(botConfig.difficulty().key())), "vote.screen.default", true,
                (voter, key) -> {
                    if (phase() != GamePhase.LOBBY || !round.isPlaying(voter)) {
                        VoteMenu.closed(voter, messages);
                        return;
                    }
                    key.flatMap(BotDifficulty::named).ifPresent(difficulty -> {
                        var previous = botDifficultyVotes.cast(voter.getUniqueId(), Optional.of(difficulty));
                        VoteMenu.confirm(voter, messages, messages(voter).get("bot.difficulty." + difficulty.key() + ".name"), previous.isPresent());
                        votesChanged();
                    });
                });
    }

    private VoteScreen.Shelf mapShelf(Player player) {
        var localized = messages(player);
        var vote = maps.vote();
        var shared = PaperLanguage.messages(BlockcraftApi.get().messages(), player);
        var cards = new ArrayList<VoteScreen.Card>();
        if (vote.offered()) {
            cards.add(new VoteScreen.Card(Optional.empty(), MenuTile.STERNENFRONT_MAP_CHANCE, Material.ENDER_PEARL, shared.get("vote.random"),
                    plain(localized, "vote.screen.chance"), List.of(shared.get("vote.random-lore")), vote.votes(Optional.empty())));
        }
        for (var choice : vote.choices()) {
            var art = mapArt.getOrDefault(choice.key(), VoteScreen.MapArt.UNKNOWN);
            String label = "vote.screen.label." + choice.key();
            String about = "vote.about." + choice.key();
            var lore = new ArrayList<Component>();
            if (localized.has(about)) lore.add(localized.get(about));
            if (!choice.builders().isEmpty()) {
                lore.add(localized.get("vote.builders", Placeholder.unparsed("builders", String.join(", ", choice.builders()))));
            }
            cards.add(new VoteScreen.Card(Optional.of(choice.key()), art.card(), art.icon(),
                    localized.get("vote.map", Placeholder.unparsed("map", choice.name())), localized.has(label) ? plain(localized, label) : choice.name(),
                    lore, vote.votes(Optional.of(choice.key()))));
        }
        var settled = vote.open() ? Optional.<Optional<String>>empty()
                : Optional.of(vote.decided().or(() -> vote.choices().stream().findFirst()).map(MapVote.Choice::key));
        return new VoteScreen.Shelf(plain(localized, vote.open() && vote.offered() ? "vote.screen.maps" : "vote.screen.map"), cards,
                vote.choiceOf(player), settled, "vote.screen.settled", vote.open(),
                (voter, key) -> {
                    if (phase() == GamePhase.LOBBY && round.isPlaying(voter) && vote.cast(voter, key)) {
                        votesChanged();
                    }
                });
    }

    private static String plain(Messages localized, String key) {
        return PlainTextComponentSerializer.plainText().serialize(localized.get(key));
    }

    /** The vote screen's title draws the votes, so everyone looking at it gets it anew, and the sidebar its standing. */
    private void votesChanged() {
        if (phase() == GamePhase.LOBBY) {
            round.players().stream().filter(player -> player.getOpenInventory().getTopInventory().getHolder(false) instanceof VoteScreen)
                    .forEach(this::openVotes);
        }
        refreshAll();
    }

    /** While choosing a spawn, the class the player deploys as next; in the lobby, the one their first deploy screen marks. */
    public void chooseClass(Player player, CombatClass combatClass) {
        if (phase() == GamePhase.ENDING || !round.isPlaying(player)) {
            return;
        }
        var fighter = fighter(player);
        fighter.combatClass(combatClass);
        fighter.choosing().ifPresent(choosing -> fighter.choosing(Optional.of(choosing.pick(Optional.empty()))));
        Sounds.EQUIP.play(player);
        BlockcraftApi.get().notifications().feedback(player, messages(player).get(phase() == GamePhase.LOBBY ? "class.noted" : "class.chosen",
                className(messages(player), factionOrSmallest(player), combatClass)));
        deployment.planning(player);
        dirty = true;
    }

    public void cycleWeapon(Player player) {
        cycleWeapon(player, fighter(player).combatClass());
    }

    private void cycleWeapon(Player player, CombatClass role) {
        if (!round.isPlaying(player) || (phase() != GamePhase.LOBBY && !deployment.deciding(player))) {
            return;
        }
        var fighter = fighter(player);
        fighter.cycleWeapon(factionOrSmallest(player), role);
        Sounds.EQUIP.play(player);
        deployment.refreshMenu(player);
    }

    public void cycleReinforcement(Player player) {
        if (!round.isPlaying(player) || !deployment.deciding(player)) {
            return;
        }
        var fighter = fighter(player);
        var faction = factionOrSmallest(player);
        if (fighter.cycleReinforcement(faction)) {
            fighter.choosing().filter(choosing -> choosing.reinforcement()
                            .filter(unit -> !reinforcementUnits.roster().affordable(player.getUniqueId(), faction, unit)).isPresent())
                    .ifPresent(choosing -> fighter.choosing(Optional.of(choosing.pick(Optional.empty()))));
        }
        deployment.refreshMenu(player);
    }

    /** While choosing, the hero the player deploys as next, if their battle points and their faction's slots allow. */
    public void chooseHero(Player player, Hero hero) {
        var fighter = fighters.get(player.getUniqueId());
        var faction = factionOf(player);
        if (!fighting() || fighter == null || fighter.choosing().isEmpty() || faction.isEmpty()) {
            return;
        }
        if (!heroes.affordable(player, faction.get(), hero)) {
            deployment.refuse(player, unitRefusal(player, heroes.open(faction.get(), hero), "hero." + hero.key() + ".short",
                    heroes.cost(faction.get())));
            return;
        }
        fighter.choosing(Optional.of(fighter.choosing().get().pick(Optional.of(hero))));
        Sounds.EQUIP.play(player);
        BlockcraftApi.get().notifications().feedback(player, messages(player).get("hero.chosen", Placeholder.component("hero", heroes.name(hero))));
        deployment.planning(player);
    }

    public void chooseReinforcement(Player player, Reinforcement unit) {
        var fighter = fighters.get(player.getUniqueId());
        var faction = factionOf(player);
        if (!fighting() || fighter == null || fighter.choosing().isEmpty() || faction.isEmpty()) {
            return;
        }
        var units = reinforcementUnits.roster();
        if (!units.affordable(player.getUniqueId(), faction.get(), unit)) {
            deployment.refuse(player, unitRefusal(player, units.open(faction.get(), unit), "reinforcement." + unit.key() + ".short",
                    reinforcementUnits.cost(unit)));
            return;
        }
        fighter.choosing(Optional.of(fighter.choosing().get().pick(unit)));
        Sounds.EQUIP.play(player);
        BlockcraftApi.get().notifications().feedback(player, messages(player).get("reinforcement.chosen",
                Placeholder.component("unit", reinforcementUnits.name(unit, messages(player)))));
        deployment.planning(player);
    }

    /** Why a hero or a reinforcement cannot be picked: the battle points still missing, or that its slot is taken. */
    private Component unitRefusal(Player player, boolean open, String name, int cost) {
        var messages = messages(player);
        var unit = Placeholder.component("unit", messages.get(name));
        return open ? messages.get("deploy.refused.points", unit, Formatter.number("missing", cost - heroes.points(player)))
                : messages.get("deploy.refused.taken", unit);
    }

    private void lobbySecond(int remaining) {
        if (remaining > voteClosesAt) {
            return;
        }
        boolean closes = !maps.decided();
        maps.decide();
        if (closes) {
            round.players().forEach(hotbar::refreshChoices);
            votesChanged();
        }
    }

    /** Moves the round onto the chosen map, whose posts, scenery and devices replace the main world's. */
    private void play(FrontMap chosen) {
        if (chosen == map) {
            return;
        }
        map = chosen;
        posts = new Posts(messages, map.posts(), config.captureSeconds());
        effects.mapChanged();
        spectacle.mapChanged();
        fieldObjectives.load(maps.file(FIELD_OBJECTIVES));
        round.playArea(map.world(), map.playArea());
        round.map(map.name());
    }

    private void start() {
        if (maps.copying()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("vote.preparing"));
            countdown.retry();
            return;
        }
        teams.assignRest(round.players().stream().map(Player::getUniqueId).toList()).forEach((id, faction) -> {
            var player = Bukkit.getPlayer(id);
            if (player != null) {
                BlockcraftApi.get().tabTeams().color(player, faction.text());
                player.sendMessage(messages(player).get("faction.assigned", factionName(faction, messages(player))));
            }
        });
        if (!bots.enabled() && Arrays.stream(Faction.values()).anyMatch(faction -> teams.size(faction) == 0)) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("lobby.no-opponent"));
            teamRoster.refresh();
            countdown.start();
            return;
        }
        for (var player : round.players()) {
            BlockcraftApi.get().visuals().clearAccent(player);
            intro.cancel(player);
        }
        play(maps.chosen());
        round.enter(GamePhase.INGAME);
        secondsLeft = config.roundSeconds();
        for (var player : round.players()) {
            roster.put(player.getUniqueId(), teams.of(player.getUniqueId()).orElseThrow());
            PlayerReset.reset(player, GameMode.ADVENTURE);
            player.setGameMode(GameMode.SPECTATOR);
            player.setInvulnerable(true);
            player.teleport(map.overview());
        }
        refreshAll();
        var difficulties = List.of(BotDifficulty.values());
        boolean voted = difficulties.stream().anyMatch(difficulty -> botDifficultyVotes.votes(Optional.of(difficulty)) > 0);
        var difficulty = voted ? botDifficultyVotes.winner(difficulties, ThreadLocalRandom.current()).orElse(botConfig.difficulty())
                : botConfig.difficulty();
        bots.difficulty(difficulty);
        botDifficulty = difficulty;
        if (bots.enabled() && voted) {
            PaperLanguage.broadcast(language -> {
                var localized = messages.forLanguage(language);
                return localized.get("bot.difficulty.selected", Placeholder.component("difficulty",
                        localized.get("bot.difficulty." + difficulty.key() + ".name")));
            });
        }
        PaperLanguage.broadcast(language -> messages.forLanguage(language).getJoined("round.start"));
        if (music.enabled()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("round.music-credit"));
        }
        startChatFadesAt = Bukkit.getCurrentTick() + CHAT_LINE_TICKS;
        intro.start(round.players(), this::beginBattle);
    }

    /**
     * Ticks until the chat lines of the round's start have left the screen: the countdown, the start, the side a player
     * was assigned, the bots' strength and the opening lines. They would lie over the heat meter of whoever lands
     * before, which only happens when every player skips the intro in its first seconds.
     */
    long startChatTicks() {
        return Math.max(0, startChatFadesAt - Bukkit.getCurrentTick());
    }

    private void beginBattle() {
        if (phase() != GamePhase.INGAME) return;
        tick = 0;
        loggedFailures.clear();
        fieldKills.clear();
        reinforcements = new Reinforcements(config.tickets());
        ticketsBefore.clear();
        acts = new RoundActs(config.acts(), config.tickets());
        front = Optional.empty();
        relic = new Relic(this, map.relic(), config.relic().firstSeconds() * TICKS_PER_SECOND);
        posts.show();
        fieldObjectives.start();
        if (presentationConfig.holographicPosts()) posts.holograms(plugin);
        bots.fill();
        speeders.start();
        battlefield.start();
        for (var player : round.players()) {
            var faction = teams.of(player.getUniqueId()).orElseThrow();
            roster.put(player.getUniqueId(), faction);
            deployment.beginFirst(player);
        }
        round.spectators().forEach(spectator -> spectator.teleport(map.spectatorSpawn()));
        for (var faction : Faction.values()) {
            var names = teams.members(faction).stream().map(Bukkit::getPlayer).filter(Objects::nonNull).map(Player::getName).toList();
            if (names.size() > 1) {
                PaperLanguage.broadcast(language -> {
                    var localized = messages.forLanguage(language);
                    return localized.get("round.faction", factionName(faction, localized),
                            Placeholder.unparsed("players", String.join(", ", names)));
                });
            }
        }
        secondsLeft = config.roundSeconds();
        round.clock(new TimerBar(messages, "timer.round", config.roundSeconds()), remaining -> {
            secondsLeft = remaining;
            clockTicked(remaining);
            dirty |= round.clockOnSidebar();
        }, () -> {
            var end = RoundEnd.atClockExpiry(reinforcements);
            endRound(end.winner(), end.cause());
        });
        loop = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRound, 1L, 1L);
        refreshAll();
    }

    private void tickRound() {
        tick++;
        if (!hold.fighting()) {
            guarded("round close", () -> hold.close(tick).ifPresent(this::closeRound));
            return;
        }
        guarded("effects", () -> effects.tick(tick));
        guarded("distant battle", () -> distantBattle.tick(tick));
        guarded("spectacle", () -> spectacle.tick(tick));
        guarded("posts", () -> posts.tick(tick));
        guarded("music", this::playMusic);
        guarded("radio", () -> radio.tick(tick, round.players().stream()
                .filter(player -> player.isOnline() && player.getWorld().equals(map.world()) && !intro.running()
                        && !Scenes.isViewing(player))
                .flatMap(player -> factionOf(player).stream().map(faction -> new BattleRadio.Listener(player, faction,
                        BlockcraftApi.get().resourcePack().applied(player)))).toList()));
        guarded("bots", () -> bots.tick(tick));
        guarded("bolts", bolts::tick);
        guarded("glint", () -> glint.tick(tick));
        guarded("gadgets", () -> gadgets.tick(tick));
        guarded("field objectives", () -> fieldObjectives.tick(tick));
        guarded("relic", () -> relic.tick(tick));
        guarded("heroes", () -> heroes.tick(tick));
        guarded("speeders", () -> speeders.tick(tick));
        guarded("battlefield", () -> battlefield.tick(tick));
        for (var player : round.players()) {
            var fighter = fighters.get(player.getUniqueId());
            if (fighter == null) {
                continue;
            }
            if (fighter.onField()) {
                guarded("heat", () -> {
                    if (player.isSprinting()) {
                        fighter.sprinted(tick);
                    }
                    fighter.heat().tick(tick);
                    float heat = fighter.heat().level();
                    // Every call resends the experience bar, so a cold gun would cost a packet a tick.
                    if (player.getExp() != heat) {
                        player.setExp(heat);
                    }
                });
                guarded("aim", () -> aim(player, fighter));
                guarded("combat", () -> combat.tick(player));
                guarded("feedback", () -> {
                    feedback.aim(player);
                    feedback.screen(player);
                });
            } else {
                guarded("deployment", () -> deployment.deployWhenDue(player, fighter));
            }
            guarded("client link", () -> link.tick(player, fighter, tick));
        }
        guarded("minimap", () -> minimap.tick(tick));
        if (tick % TICKS_PER_SECOND == 0) {
            guarded("second", this::second);
        }
    }

    /** Runs one subsystem's tick so that its failure skips only itself, and logs that failure once a round. */
    private void guarded(String subsystem, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            if (loggedFailures.add(subsystem)) {
                plugin.getSLF4JLogger().error("Sternenfront's {} failed this tick; later failures this round go unlogged", subsystem, e);
            }
        }
    }

    private void playMusic() {
        music.tick(tick, secondsLeft, lowestTickets(), acts.act() == RoundActs.Act.LAST_STAND);
    }

    private int lowestTickets() {
        return Math.min(reinforcements.left(Faction.KOLONIEN), reinforcements.left(Faction.HEGEMONIE));
    }

    private void second() {
        var field = new LinkedHashMap<LivingEntity, Faction>();
        combatants().forEach(entity -> factionOf(entity).ifPresent(faction -> field.put(entity, faction)));
        int alertCooldown = config.radioCooldownSeconds() * 20;
        guarded("post captures", () -> {
            var update = posts.second(field, tick, alertCooldown);
            for (var defender : Faction.values()) {
                Posts.Alert.heard(update.alerts(), defender, posts::priority).ifPresent(alert -> playersOf(defender).forEach(player -> {
                    Sounds.CORE_ALARM.play(player);
                    notice(player, "post.alert-banner", posts.name(alert.index(), messages(player)));
                }));
            }
            update.changes().forEach(this::postChanged);
            if (callouts.notchVolume() > 0) {
                update.notches().forEach(notch -> notch.movers().stream().filter(this::onField).forEach(player -> player.playSound(player, Sound.BLOCK_NOTE_BLOCK_HAT,
                        SoundCategory.PLAYERS, callouts.notchVolume(), (float) (0.8 + notch.share()))));
            }
        });
        if ((tick / TICKS_PER_SECOND) % config.bleedSeconds() == 0) {
            guarded("bleed", () -> reinforcements.bleed(posts.owners(), this::bleedWeight));
            dirty = true;
        }
        guarded("headquarters", () -> field.forEach(this::guardHeadquarters));
        guarded("regeneration", () -> field.keySet().stream().filter(Player.class::isInstance).map(Player.class::cast)
                .forEach(this::regenerate));
        guarded("deploy screens", () -> round.players().forEach(deployment::showChoosing));
        if (phase() == GamePhase.INGAME && reinforcements.exhausted()) {
            endRound(reinforcements.leader(), RoundEnd.Cause.TICKETS);
            return;
        }
        guarded("ticket warnings", this::warnTickets);
        guarded("acts", () -> acts.second(lowestTickets(), tick / TICKS_PER_SECOND).ifPresent(this::actBegins));
        guarded("objective", () -> objective.update(reinforcements, Reinforcements.drain(posts.owners(), this::bleedWeight),
                config.bleedSeconds(), secondsLeft, secondsLeft <= callouts.finalSeconds(), tick));
        if (dirty) {
            dirty = false;
            guarded("scoreboards", this::refreshAll);
        }
    }

    private int bleedWeight(int post) {
        return acts.bleedWeight(posts.priority(post));
    }

    private void clockTicked(int remaining) {
        if (!fighting()) {
            return;
        }
        if (callouts.timeWarnings().contains(remaining)) {
            var minutes = Formatter.number("minutes", remaining / 60);
            for (var player : round.players()) {
                factionOf(player).ifPresent(side -> {
                    int own = reinforcements.left(side);
                    int enemy = reinforcements.left(side.enemy());
                    notice(player, "round.ends-banner", minutes, Placeholder.component("standing", messages(player).get(
                            own > enemy ? "round.ahead" : own < enemy ? "round.behind" : "round.level",
                            Formatter.number("own", own), Formatter.number("enemy", enemy))));
                });
            }
        }
        if (remaining == callouts.finalSeconds() && callouts.finalVolume() > 0) {
            round.players().forEach(player -> player.playSound(player, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS,
                    callouts.finalVolume(), 0.8f));
        }
    }

    /** Everyone hears the hero's own cue, and everyone but the hero reads who landed for which side. */
    void heroEntered(Player hero, Faction faction, Hero chosen) {
        var cue = switch (chosen) {
            case JEDI, SITH, CHAMPION -> SoundCue.SABER_IGNITE;
            case BOUNTY_HUNTER -> SoundCue.JETPACK;
            case COMMANDER -> SoundCue.RALLY;
        };
        for (var player : Bukkit.getOnlinePlayers()) {
            cue.playTo(player, callouts.heroVolume());
            if (!player.equals(hero)) {
                var localized = messages(player);
                notice(player, "hero.entered-banner", factionName(faction, localized), Placeholder.component("hero", heroes.name(chosen, localized)));
            }
        }
    }

    private void warnTickets() {
        var low = EnumSet.noneOf(Faction.class);
        for (var faction : Faction.values()) {
            int left = reinforcements.left(faction);
            if (Reinforcements.crossed(ticketsBefore.getOrDefault(faction, config.tickets()), left, callouts.ticketWarnings()).isPresent()) {
                low.add(faction);
            }
            ticketsBefore.put(faction, left);
        }
        if (low.isEmpty()) return;
        for (var player : round.players()) {
            factionOf(player).ifPresent(side -> {
                int own = reinforcements.left(side);
                int enemy = reinforcements.left(side.enemy());
                if (low.contains(side) && low.contains(side.enemy())) {
                    notice(player, "tickets.low-both", Formatter.number("own", own), Formatter.number("enemy", enemy));
                } else if (low.contains(side)) {
                    notice(player, "tickets.low-own", Formatter.number("tickets", own));
                } else {
                    notice(player, "tickets.low-enemy", Formatter.number("tickets", enemy));
                }
            });
        }
    }

    private void actBegins(RoundActs.Act act) {
        switch (act) {
            case SKIRMISH -> { }
            case ASSAULT -> assaultBegins();
            case LAST_STAND -> lastStandBegins();
        }
        dirty = true;
    }

    private void assaultBegins() {
        var picked = PriorityPost.pick(reinforcements, posts.owners());
        front = Optional.of(picked);
        posts.priority(OptionalInt.of(picked.post()));
        radio.act(BattleRadio.Event.ASSAULT, picked.post());
        bots.reconsider();
        spectacle.assaultBegins(picked.trailing(), spawnSpots.dropshipSpot(picked, 0, 0));
        announceAct("assault", picked.trailing(), posts.name(picked.post()),
                Formatter.number("weight", config.acts().priorityBleed()));
    }

    /** The last stand aims its comeback at whoever trails now, which need not be who trailed when the assault began. */
    private void lastStandBegins() {
        var trailing = PriorityPost.trailing(reinforcements, posts.owners());
        boolean turned = front.filter(assault -> assault.trailing() != trailing).isPresent();
        front = front.map(assault -> new PriorityPost(trailing, assault.post()));
        if (turned) {
            front.ifPresent(assault -> spectacle.assaultBegins(trailing, spawnSpots.dropshipSpot(assault, 0, 0)));
        }
        posts.priority(OptionalInt.empty());
        radio.act(BattleRadio.Event.LAST_STAND, -1);
        heroes.comeback(trailing);
        bots.sightShare(config.acts().stormSightShare());
        playMusic();
        spectacle.lastStandBegins();
        announceAct("last-stand", trailing, Formatter.number("weight", config.acts().lastStandBleed()),
                Formatter.number("cost", heroes.cost(trailing)));
    }

    private void announceAct(String act, Faction faction, TagResolver... details) {
        banner(player -> messages(player).get("act." + act + ".banner", details));
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get("act." + act + ".chat",
                    TagResolver.resolver(TagResolver.resolver(details), factionName(faction, localized)));
        });
    }

    private void postChanged(Posts.Event event) {
        switch (event.change()) {
            case CommandPost.Change.Captured captured -> {
                presentation.captured(event.index(), captured.by(), event.present());
                radio.post(BattleRadio.Event.CAPTURED, captured.by(), event.index(), tick);
                event.present().forEach(player -> {
                    summary.awardCoins(player, config.rewards().capture());
                    awardPoints(player, heroes.config().points().capture(), CombatFeedback.Reward.CAPTURE);
                });
                announce(captured.by());
                playersOf(captured.by()).filter(player -> !event.present().contains(player))
                        .forEach(player -> notice(player, "post.capture-banner", posts.name(event.index(), messages(player))));
            }
            case CommandPost.Change.Neutralised neutralised -> {
                radio.post(BattleRadio.Event.LOST, neutralised.from(), event.index(), tick);
                event.present().forEach(player -> awardPoints(player, heroes.config().points().neutralise(),
                        CombatFeedback.Reward.NEUTRALISE));
                announce(neutralised.from().enemy());
                playersOf(neutralised.from())
                        .forEach(player -> notice(player, "post.lost-banner", posts.name(event.index(), messages(player))));
            }
        }
        dirty = true;
    }

    private void announce(Faction gaining) {
        playersOf(gaining).forEach(Sounds.NOTIFY::play);
    }

    private Stream<Player> playersOf(Faction faction) {
        return round.players().stream().filter(player -> factionOf(player).filter(faction::equals).isPresent());
    }

    /** A line under the objective unless a banner or the landing's lines have it, which drops it. */
    private void notice(Player player, String key, TagResolver... details) {
        if (!fighting()) {
            return;
        }
        minimap.notice(player, messages(player).get(key, details), callouts.bannerTicks());
    }

    private void guardHeadquarters(LivingEntity player, Faction faction) {
        var enemyBase = map.headquarters().get(faction.enemy());
        if (enemyBase != null && enemyBase.zone().contains(player.getLocation().toVector())) {
            if (player instanceof Player human) {
                BlockcraftApi.get().notifications().feedback(human, messages(human).get("headquarters.warning"));
            }
            player.damage(config.headquartersDamage(), DamageSource.builder(DamageType.MAGIC).build());
        }
    }

    private void regenerate(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter != null && tick - fighter.lastHurt() >= config.regen().delaySeconds() * TICKS_PER_SECOND) {
            heal(player, config.regen().perSecond());
        }
    }

    /** True if the player had health to gain. */
    public boolean heal(Player player, double amount) {
        return heal((LivingEntity) player, amount);
    }

    public boolean heal(LivingEntity entity, double amount) {
        return heal(entity, amount, Optional.empty());
    }

    public boolean heal(Player healer, LivingEntity entity, double amount) {
        return heal(entity, amount, Optional.of(healer));
    }

    private boolean heal(LivingEntity entity, double amount, Optional<Player> healer) {
        var max = entity.getAttribute(Attribute.MAX_HEALTH);
        if (!onField(entity) || max == null || amount <= 0 || entity.getHealth() >= max.getValue()) {
            return false;
        }
        double before = entity.getHealth();
        entity.setHealth(Math.min(max.getValue(), before + amount));
        support.healed(entity, healer, entity.getHealth() - before);
        return true;
    }

    public void fireBot(Mob shooter, Faction faction, Blaster blaster, Vector aim, double damageScale, boolean headshots) {
        var muzzle = effects.fire(shooter, faction, blaster, aim, bots.heat(shooter));
        var stats = config.stats(blaster);
        bolts.fire(shooter, faction, blaster, stats.scaled(damageScale, headshots), aim, muzzle);
        shotSound(shooter, blaster, BOT_SHOT_VOLUME);
        Bukkit.getPluginManager().callEvent(new ShotEvent(shooter));
    }

    public void botDied(LivingEntity victim, Faction faction, Bots.Squadmate bot, Optional<Player> killer, int points) {
        var named = new KillFeed.Named(minimap.botName(faction, bot), HudPanel.Tint.of(faction.text()));
        support.killed(victim, named, killer, points);
        reinforcements.lose(faction, 1);
        killer.filter(this::isPlaying).filter(player -> factionOf(player).filter(own -> own != faction).isPresent()).ifPresent(player -> {
            killFeed.add(player.getUniqueId(), dealingHeadshot ? KillFeed.Kind.HEADSHOT : KillFeed.Kind.KILL, Optional.of(named), tick);
            analytics.botDied(bot.role(), player);
            summary.awardMobKill(player, config.rewards().botKill());
            awardPoints(player, points, CombatFeedback.Reward.KILL);
            fieldKills.merge(player.getUniqueId(), 1, Integer::sum);
            feedback.hit(player, HitMarker.KILL);
            killBonuses(player, points, dealingHeadshot);
            if (onField(player) && streaks.botKill(player.getUniqueId())) {
                earnStrike(player);
            }
        });
        dirty = true;
    }

    /** The client mod is there: it gets the arsenal, and a life if its player is on the field already. */
    public void clientHello(Player player) {
        link.arsenal(player);
        var fighter = fighters.get(player.getUniqueId());
        if (fighter != null && onField(player)) {
            factionOf(player).ifPresent(faction -> link.life(player, fighter, faction));
        }
    }

    public void clientAim(Player player, boolean raised) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter != null) {
            fighter.aim(raised);
        }
    }

    /**
     * A fresh pull of the trigger during a vent tries the vent's window. Every pull gets the gun's state back, since the
     * client may still show a vent that has ended here.
     */
    public void clientTrigger(Player player, boolean down) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter == null || !down) {
            return;
        }
        fighter.shots().changed();
        if (!onField(player) || !fighter.heat().venting(tick)) {
            return;
        }
        switch (fighter.heat().pull(tick, link.shotRules().ventSeenAt(tick, player.getPing()))) {
            case CAUGHT -> vented(player);
            case MISSED -> ventMissed(player);
            case NOT_COUNTED -> { }
        }
        fighter.shots().changed();
    }

    /**
     * A bolt the client mod fired and drew already. Checked against the rules, it fires along the client's look, off it
     * by this life's seeded spread, and everyone but the shooter sees and hears it.
     */
    public void clientShot(Player player, ToServer.Shot shot) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter == null) {
            return;
        }
        var faction = factionOf(player);
        var blaster = faction.flatMap(fighter::blaster)
                .filter(held -> HotbarItem.of(player.getInventory().getItemInMainHand(), Blaster.class).filter(held::equals).isPresent());
        var view = player.getLocation();
        var shooter = new ClientShots.Shooter(tick, onField(player), player.isInsideVehicle(), view.getYaw(), view.getPitch(),
                player.isSprinting(), fighter.sprintedAt());
        var gun = blaster.map(held -> new ClientShots.Gun(firing(player, held), handling.factors(held), fighter.heat()));
        var verdict = fighter.shots().check(shot, shooter, gun, link.shotRules());
        if (!verdict.fires() || faction.isEmpty() || blaster.isEmpty()) {
            return;
        }
        if (verdict != ClientShots.Verdict.FOLLOWED) {
            fighter.endProtection();
            Bukkit.getPluginManager().callEvent(new ShotEvent(player));
            if (verdict == ClientShots.Verdict.OVERHEATED) {
                overheated(player);
            }
        }
        var stats = firing(player, blaster.get());
        // The check found the gun up within its sprint grace, where aiming(player) may still see it lowered.
        double spread = handling.spread(blaster.get(), stats.spread(), posture(player, fighter.aimRaised()), fighter.heat().level());
        var aimed = Spread.scatter(Spread.Direction.look(shot.yaw(), shot.pitch()), fighter.spreadSeed(), shot.sequence(), spread);
        shoot(player, shot.sequence(), faction.get(), blaster.get(), new Vector(aimed.x(), aimed.y(), aimed.z()));
        player.setExp(fighter.heat().level());
    }

    public ClientLink link() {
        return link;
    }

    /** Whether {@code player}'s gun is down from a sprint, which it holds until its blaster's recovery has passed. */
    public boolean lowered(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        return fighter != null && (player.isSprinting() || factionOf(player).flatMap(fighter::blaster)
                .filter(blaster -> handling.lowered(blaster, fighter.sprintedAt(), tick)).isPresent());
    }

    public WeaponHandling handling() {
        return handling;
    }

    /** The blaster as it fires in {@code shooter}'s hands now, which siege mode changes. */
    public Blaster.Stats firing(LivingEntity shooter, Blaster blaster) {
        var stats = config.stats(blaster);
        return gadgets.sieging(shooter) ? config.siegeMode().apply(stats) : stats;
    }

    /** A vehicle's forward gun shares the rider's heat and experience bar, so boarding cannot skip a vent. */
    public boolean fireCannon(Player rider, Faction faction, Blaster.Stats stats, Location muzzle, Vector nose) {
        var fighter = fighters.get(rider.getUniqueId());
        if (fighter == null || !onField(rider)
                || !heatAllows(rider, fighter, fighter.heat().fire(tick, stats.cooldownTicks(), stats.heat()))) {
            return false;
        }
        fighter.shots().firedElsewhere();
        fighter.endProtection();
        Bukkit.getPluginManager().callEvent(new ShotEvent(rider));
        bolts.fire(rider, faction, Blaster.SPEEDER_CANNON, stats, muzzle, nose);
        Blaster.SPEEDER_CANNON.shotSound().play(muzzle, SHOT_VOLUME);
        rider.setExp(fighter.heat().level());
        return true;
    }

    private boolean heatAllows(Player player, Fighter fighter, Heat.Trigger trigger) {
        return switch (trigger) {
            case TOO_SOON -> false;
            case VENTING -> {
                switch (fighter.heat().pull(tick)) {
                    case CAUGHT -> vented(player);
                    case MISSED -> ventMissed(player);
                    case NOT_COUNTED -> { }
                }
                fighter.shots().changed();
                yield false;
            }
            case OVERHEATED -> {
                overheated(player);
                yield true;
            }
            case FIRED -> true;
        };
    }

    private void shoot(Player player, int sequence, Faction faction, Blaster blaster, Vector direction) {
        var muzzle = effects.fire(player, faction, blaster, direction, fighter(player).heat().level());
        bolts.fireClientShot(player, sequence, faction, blaster, firing(player, blaster), direction, muzzle);
        float shift = 1 + (float) ThreadLocalRandom.current().nextDouble(-SHOT_SHIFT, SHOT_SHIFT);
        blaster.shotSound().playAround(player, SHOT_VOLUME, shift);
        if (blaster.repeater()) {
            SoundCue.BLASTER_HEAVY_THUMP.playAround(player, SHOT_VOLUME * effects.config().heavyBlaster().thumpVolume(), shift);
        }
    }

    private void shotSound(LivingEntity shooter, Blaster blaster, float volume) {
        float shift = 1 + (float) ThreadLocalRandom.current().nextDouble(-SHOT_SHIFT, SHOT_SHIFT);
        blaster.shotSound().playFrom(shooter, volume, shift);
        if (blaster.repeater()) {
            SoundCue.BLASTER_HEAVY_THUMP.playFrom(shooter, volume * effects.config().heavyBlaster().thumpVolume(), shift);
        }
    }

    private void overheated(Player player) {
        var eye = player.getEyeLocation();
        player.getWorld().playSound(eye, Sound.BLOCK_FIRE_EXTINGUISH, 0.7f, 1.6f);
        player.getWorld().spawnParticle(Particle.SMOKE, eye.add(eye.getDirection().multiply(0.6)), 8, 0.1, 0.1, 0.1, 0.02);
        feedback.notice(player, messages(player).get("blaster.overheated"));
    }

    private void vented(Player player) {
        var eye = player.getEyeLocation();
        var muzzle = eye.clone().add(eye.getDirection().multiply(0.6));
        player.getWorld().playSound(eye, Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.7f);
        player.getWorld().playSound(eye, Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.3f);
        player.getWorld().spawnParticle(Particle.CLOUD, muzzle, 6, 0.08, 0.08, 0.08, 0.03);
        player.getWorld().spawnParticle(Particle.WHITE_SMOKE, muzzle, 8, 0.1, 0.1, 0.1, 0.02);
        player.setExp(0);
        feedback.notice(player, messages(player).get("blaster.vent-hit"));
    }

    private void ventMissed(Player player) {
        player.playSound(player.getEyeLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.9f, 0.5f);
        player.playSound(player.getEyeLocation(), Sound.BLOCK_LAVA_EXTINGUISH, SoundCategory.PLAYERS, 0.4f, 1.4f);
        feedback.notice(player, messages(player).get("blaster.vent-miss"));
    }

    /** F uses the first ability of a class or a hero, Q the second. */
    public void useAbility(Player player, int index) {
        var fighter = fighters.get(player.getUniqueId());
        if (fighter == null || !onField(player) || player.isInsideVehicle()) {
            return;
        }
        if (fighter.hero().isPresent()) {
            var abilities = fighter.hero().get().abilities();
            if (index < abilities.size()) {
                useHeroAbility(player, abilities.get(index));
            }
            return;
        }
        var abilities = factionOf(player).map(fighter::abilities).orElse(List.of());
        if (index < abilities.size()) {
            useAbility(player, abilities.get(index));
        }
    }

    private void useHeroAbility(Player player, HeroAbility ability) {
        var hero = heroOf(player);
        var faction = factionOf(player);
        if (hero.isEmpty() || faction.isEmpty() || !onField(player) || player.isInsideVehicle() || !hero.get().abilities().contains(ability)) {
            return;
        }
        if (player.hasCooldown(ability.material())) {
            cooling(player, messages(player).get("hero.ability." + ability.key() + ".name"), player.getCooldown(ability.material()));
            return;
        }
        if (!heroes.powers().ready(player, ability)) {
            Sounds.MENU_DENY.play(player);
            return;
        }
        if (!heroes.powers().use(player, faction.get(), hero.get(), ability, tick)) {
            feedback.notice(player, messages(player).get("hero.no-target"));
            Sounds.MENU_DENY.play(player);
            return;
        }
        fighter(player).endProtection();
        player.setCooldown(ability.material(), heroes.config().cooldownTicks(ability));
    }

    /** The one orbital strike a kill streak earned: thrown like the Commander's, then gone. */
    public void throwStreakStrike(Player player) {
        var faction = factionOf(player);
        if (faction.isEmpty() || !onField(player) || player.isInsideVehicle()) {
            return;
        }
        if (!strikesReady.remove(player.getUniqueId())) {
            return;
        }
        fighter(player).endProtection();
        heroes.powers().orbital(player, faction.get(), tick);
    }

    private void cooling(Player player, Component ability, int ticks) {
        feedback.notice(player, messages(player).get("ability.cooldown",
                Placeholder.component("ability", ability), Formatter.number("seconds", (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND)));
        Sounds.MENU_DENY.play(player);
    }

    public boolean strikeReady(Player player) {
        return strikesReady.contains(player.getUniqueId());
    }

    public void useAbility(Player player, Ability ability) {
        var fighter = fighters.get(player.getUniqueId());
        var faction = factionOf(player);
        if (fighter == null || faction.isEmpty() || !onField(player) || player.isInsideVehicle() || fighter.hero().isPresent()
                || !fighter.abilities(faction.get()).contains(ability)) {
            return;
        }
        var charges = fighter.charges(ability);
        if (charges.stored(tick) == 0) {
            cooling(player, messages(player).get(ability.messageKey(faction.get()) + ".name"), charges.ticksToNext(tick));
            return;
        }
        if (!gadgets.use(player, fighter, faction.get(), ability, tick)) {
            feedback.notice(player, messages(player).get("ability.no-room"));
            Sounds.MENU_DENY.play(player);
            return;
        }
        if (ability == Ability.GRENADE || ability == Ability.MINING_CHARGE) {
            fighter.endProtection();
        }
        charges.use(tick);
        player.setCooldown(ability.material(), charges.stored(tick) == 0 ? charges.ticksToNext(tick) : 0);
    }

    /** The second jump, or the champion's F ability, leaps with the blade. */
    public void leap(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        var hero = fighter == null ? Optional.<Hero>empty() : fighter.hero().filter(Hero::bladed);
        if (hero.isEmpty() || !onField(player) || player.isInsideVehicle() || !Combat.holdsBlade(player)) {
            return;
        }
        if (combat.leapCooldown(player) > 0) {
            return;
        }
        var saber = heroes.config().saber();
        boolean champion = hero.get() == Hero.CHAMPION;
        gadgets.leap(player, fighter, champion ? config.relic().leapForward() : saber.leapForward(),
                champion ? config.relic().leapUp() : saber.leapUp(), tick, SoundCue.FORCE_PUSH);
        int seconds = champion ? config.relic().leapCooldownSeconds() : saber.leapCooldownSeconds();
        combat.startLeapCooldown(player, seconds * TICKS_PER_SECOND);
    }

    /**
     * A bolt flying along {@code direction} hurts its victim and pushes a bot a little along its flight. The map's
     * datapack tags arrow damage {@code no_impact} and {@code no_knockback}, so the hurt neither knocks anyone back nor
     * sends a player the server's velocity, which would replace the run their own client moves them by. A headshot
     * rattles a player's view; any hit throws a bot's aim off.
     */
    public void boltHit(LivingEntity shooter, Blaster blaster, LivingEntity victim, double damage, boolean headshot, Vector direction) {
        if (isProtected(victim)) {
            victim.getWorld().spawnParticle(Particle.ENCHANTED_HIT, victim.getLocation().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.1);
            return;
        }
        if (victim instanceof Player) {
            lastBolt.put(victim.getUniqueId(), blaster);
        }
        hurt(shooter, victim, damage, DamageSource.builder(DamageType.ARROW), headshot);
        if (victim.isDead() || speeders.faction(victim).isPresent()) {
            return;
        }
        if (victim instanceof Player player) {
            feedback.boltTaken(player, direction);
            if (headshot) {
                feedback.headshotTaken(player, direction);
            }
            return;
        }
        var push = hitPush.of(victim, direction, damage);
        if (push.lengthSquared() > 0) {
            victim.setVelocity(victim.getVelocity().add(push));
        }
        bots.hit(victim, headshot, tick);
    }

    /** Hurts the victim in {@code by}'s name, so the kill is theirs, and shows them the hit. */
    public boolean strike(LivingEntity by, LivingEntity victim, double damage, DamageType type) {
        if (isProtected(victim)) {
            return false;
        }
        double before = victim.getHealth() + victim.getAbsorptionAmount();
        lastBolt.remove(victim.getUniqueId());
        hurt(by, victim, damage, DamageSource.builder(type), false);
        return victim.getHealth() + victim.getAbsorptionAmount() < before;
    }

    public void blast(LivingEntity thrower, LivingEntity victim, double damage, Location at) {
        if (isProtected(victim)) {
            return;
        }
        lastBolt.remove(victim.getUniqueId());
        var previous = selfExplosion;
        if (thrower.equals(victim)) {
            selfExplosion = victim.getUniqueId();
        }
        try {
            hurt(thrower, victim, damage, DamageSource.builder(DamageType.PLAYER_EXPLOSION).withDamageLocation(at), false);
        } finally {
            selfExplosion = previous;
        }
    }

    /** Hurts everyone {@code blast} reaches from {@code at} with no wall for cover; {@code struck} then gets each of them and the way from {@code at} to them. */
    public void blastAround(Location at, Blast blast, BiConsumer<LivingEntity, Vector> struck) {
        for (var target : targets()) {
            if (!target.getWorld().equals(at.getWorld())) {
                continue;
            }
            var away = target.getLocation().add(0, target.getHeight() / 2, 0).toVector().subtract(at.toVector());
            double distance = away.length();
            boolean own = blast.hurtsOwner() && target.equals(blast.by()) && onField(target);
            if (distance > blast.radius() || isProtected(target) || !own && !hittable(blast.faction(), target) || !LineOfSight.clear(at, away)) {
                continue;
            }
            blast(blast.by(), target, blast.damageAt(distance), at);
            struck.accept(target, away);
        }
    }

    private void hurt(LivingEntity by, LivingEntity victim, double damage, DamageSource.Builder source, boolean headshot) {
        if (!by.equals(victim) && (by instanceof Player player ? player.isOnline() : bots.faction(by).isPresent())) {
            source.withCausingEntity(by).withDirectEntity(by);
        }
        victim.setNoDamageTicks(0);
        dealing = true;
        dealingHeadshot = headshot;
        try {
            victim.damage(damage * firingFactor(victim), source.build());
        } finally {
            dealing = false;
            dealingHeadshot = false;
        }
        if (by instanceof Player player && player.isOnline() && !player.equals(victim) && !victim.isDead()) {
            feedback.hit(player, headshot ? HitMarker.HEADSHOT : HitMarker.HIT);
        }
    }

    /** A heavy, player or bot, takes more damage from its first shot until a moment after its last and all through siege mode. */
    private double firingFactor(LivingEntity victim) {
        var lastShot = victim instanceof Player player
                ? fighterIfAny(player).filter(fighter -> fighter.hero().isEmpty() && fighter.reinforcement().isEmpty()
                        && fighter.combatClass() == CombatClass.HEAVY).map(fighter -> fighter.heat().lastShot())
                : bots.role(victim).filter(CombatClass.HEAVY::equals).flatMap(role -> bots.lastShot(victim));
        return lastShot.map(shot -> config.heavy().damageFactor(tick - shot, gadgets.sieging(victim))).orElse(1.0);
    }

    /** A melee hit that landed, such as a lightsaber's swing, marks like a bolt. */
    public void landed(Player attacker, LivingEntity victim) {
        if (!dealing && !victim.isDead() && onField(attacker)) {
            feedback.hit(attacker, HitMarker.HIT);
        }
    }

    public void swing(Player player) {
        combat.swing(player);
    }

    public Combat combat() {
        return combat;
    }

    public void deflected(Player champion, Location at) {
        deflected(champion, at, SoundCue.SABER_DEFLECT);
    }

    public void deflected(Player champion, Location at, SoundCue contact) {
        contact.play(at, 1f);
        champion.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 10, 0.2, 0.2, 0.2, 0.2);
    }

    public void relicAppeared(Location at) {
        var near = posts.indices().stream().min(Comparator.comparingDouble((Integer index) -> map.posts().get(index).center().distanceSquared(at)));
        banner(player -> near.map(index -> messages(player).get("relic.appeared-near", posts.name(index, messages(player))))
                .orElseGet(() -> messages(player).get("relic.appeared")));
    }

    private void banner(Function<Player, Component> line) {
        Bukkit.getOnlinePlayers().forEach(player -> announce(player, line.apply(player), BANNER_TICKS));
    }

    /** {@code lines} one after another where {@link #announce} writes; false for a player without the minimap's line. */
    boolean brief(Player player, List<Minimap.Line> lines) {
        return brief(player, lines, () -> { });
    }

    /** {@code shown} runs once the last of {@code lines} is on the screen, and never if the player leaves the field first. */
    boolean brief(Player player, List<Minimap.Line> lines, Runnable shown) {
        return minimap.brief(player, lines, presentationConfig.deployment().hintTicks(), shown);
    }

    /**
     * A short line centred under the objective at the chat's size, which a title would put across the crosshair. A player
     * the minimap's line does not reach, such as a spectator, gets it as a subtitle.
     */
    public void announce(Player player, Component line, int ticks) {
        if (!minimap.announce(player, line, ticks)) {
            BlockcraftApi.get().notifications().important(player, Title.title(Component.empty(), line,
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ZERO)));
        }
    }

    /** The relic makes its taker a hero of their own: the champion, with the blade, until they fall. */
    public void crown(Player player) {
        var faction = factionOf(player);
        if (faction.isEmpty() || !heroes.enlist(player, faction.get(), Hero.CHAMPION)) {
            return;
        }
        releaseReinforcement(player);
        gadgets.release(player);
        Loadouts.natural(player);
        fighter(player).hero(Optional.of(Hero.CHAMPION));
        heroes.equip(player, faction.get(), Hero.CHAMPION, tick);
        deployment.controlsChanged(player);
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get("relic.taken", Placeholder.unparsed("player", player.getName()), factionName(faction.get(), localized));
        });
        dirty = true;
    }

    private void releaseReinforcement(Player player) {
        reinforcementUnits.roster().discharge(player.getUniqueId());
        fighterIfAny(player).filter(fighter -> fighter.reinforcement().isPresent()).ifPresent(fighter -> {
            fighter.reinforcement(Optional.empty());
            fighter.makeFallSafeUntil(0);
            player.removePotionEffect(PotionEffectType.SPEED);
            player.removePotionEffect(PotionEffectType.REGENERATION);
            gadgets.release(player);
            Loadouts.natural(player);
        });
    }

    /** A hero fell or left: their slot opens, a champion's relic goes home, and whoever beat them is paid. */
    private void fallen(Player victim, Optional<Player> killer) {
        releaseReinforcement(victim);
        var fighter = fighters.get(victim.getUniqueId());
        if (fighter == null || fighter.hero().isEmpty()) {
            return;
        }
        var hero = fighter.hero().get();
        analytics.heroLeft(victim);
        fighter.hero(Optional.empty());
        heroes.discharge(victim);
        victim.setGlowing(false);
        if (!fighting()) {
            return;
        }
        var name = Placeholder.unparsed("player", victim.getName());
        if (hero == Hero.CHAMPION) {
            relic.lost(tick, config.relic().respawnSeconds() * TICKS_PER_SECOND);
            killer.ifPresentOrElse(by -> {
                summary.awardCoins(by, config.rewards().champion());
                PaperLanguage.broadcast(language -> messages.forLanguage(language).get("relic.slain", name, Placeholder.unparsed("killer", by.getName())));
            }, () -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get("relic.lost", name)));
        } else {
            killer.ifPresentOrElse(by -> {
                summary.awardCoins(by, heroes.config().reward());
                PaperLanguage.broadcast(language -> heroDefeat(language, "hero.slain", hero, name, Placeholder.unparsed("killer", by.getName())));
            }, () -> PaperLanguage.broadcast(language -> heroDefeat(language, "hero.fallen", hero, name)));
        }
        dirty = true;
    }

    private Component heroDefeat(Language language, String key, Hero hero, TagResolver... details) {
        var localized = messages.forLanguage(language);
        return localized.get(key, TagResolver.resolver(details), Placeholder.component("hero", heroes.name(hero, localized)));
    }

    public void death(PlayerDeathEvent event) {
        var victim = event.getPlayer();
        BlockcraftApi.get().visuals().clearAccent(victim);
        feedback.offField(victim);
        presentation.cancel(victim);
        combat.forget(victim);
        feedback.forget(victim);
        strikesReady.remove(victim.getUniqueId());
        victim.leaveVehicle();
        event.deathMessage(null);
        event.getDrops().clear();
        event.setDroppedExp(0);
        var blaster = Optional.ofNullable(lastBolt.remove(victim.getUniqueId()));
        if (!fighting() || !round.isPlaying(victim)) {
            return;
        }
        var resolved = summary.resolveDeath(event);
        var source = event.getDamageSource().getCausingEntity();
        analytics.playerDied(victim, source);
        var death = victim.getUniqueId().equals(selfExplosion)
                ? new DeathLines.Death(Optional.empty(), language -> messages.forLanguage(language).get("death.self-explosion", Placeholder.unparsed("player", victim.getName())))
                : source != null && bots.faction(source).isPresent()
                ? new DeathLines.Death(Optional.empty(), language -> messages.forLanguage(language).get("death.bot", Placeholder.unparsed("player", victim.getName()),
                        Placeholder.component("killer", nameOf(source).apply(messages.forLanguage(language)))))
                : resolved;
        var blasterKill = death.killer().filter(killer -> blaster.isPresent()
                && event.getDamageSource().getDamageType() == DamageType.ARROW);
        if (blasterKill.isPresent()) {
            int variant = java.util.concurrent.ThreadLocalRandom.current().nextInt();
            PaperLanguage.broadcast(language -> {
                var localized = messages.forLanguage(language);
                return localized.pick("death.blaster", variant, Placeholder.unparsed("player", victim.getName()),
                        Placeholder.unparsed("killer", blasterKill.orElseThrow().getName()),
                        Placeholder.component("weapon", localized.get("blaster." + blaster.orElseThrow().key() + ".name")));
            });
        } else {
            death.broadcast();
        }
        var victimNamed = named(victim).orElseGet(() -> new KillFeed.Named(victim.getName(), HudPanel.Tint.WHITE));
        var killedBy = death.killer().filter(killer -> !killer.equals(victim)).<LivingEntity>map(killer -> killer)
                .or(() -> Optional.ofNullable(source).filter(cause -> bots.faction(cause).isPresent())
                        .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast));
        killFeed.add(victim.getUniqueId(), KillFeed.Kind.DEATH, killedBy.flatMap(this::named), tick);
        killedBy.ifPresent(killer -> deployment.killedBy(victim, killer));
        support.killed(victim, victimNamed, death.killer().filter(killer -> !killer.equals(victim)), heroes.config().points().kill());
        death.killer().filter(killer -> !killer.equals(victim)).ifPresent(killer -> {
            killFeed.add(killer.getUniqueId(), dealingHeadshot ? KillFeed.Kind.HEADSHOT : KillFeed.Kind.KILL, Optional.of(victimNamed), tick);
            summary.awardKill(killer, victim, Defeat.RESPAWN);
            fieldKills.merge(killer.getUniqueId(), 1, Integer::sum);
            awardPoints(killer, heroes.config().points().kill(), CombatFeedback.Reward.KILL);
            feedback.hit(killer, HitMarker.KILL);
            killBonuses(killer, heroes.config().points().kill(), dealingHeadshot);
            if (onField(killer) && streaks.kill(killer.getUniqueId())) {
                earnStrike(killer);
            }
        });
        streaks.death(victim.getUniqueId());
        summary.death(victim);
        lowerAim(victim);
        fallen(victim, death.killer());
        factionOf(victim).ifPresent(faction -> reinforcements.lose(faction, 1));
        round.respawn(victim, RESPAWN_TICKS);
        dirty = true;
    }

    /** A fighter's name as the round shows it: a player's own, a bot's call sign. */
    public java.util.function.Function<Messages, Component> nameOf(Entity fighter) {
        return bots.nameRenderer(fighter).orElseGet(() -> {
            var name = fighter instanceof Player player ? Component.text(player.getName())
                    : Optional.ofNullable(fighter.customName()).orElseGet(() -> Component.text(fighter.getName()));
            return messages -> name;
        });
    }

    public void respawn(PlayerRespawnEvent event) {
        var player = event.getPlayer();
        if (phase() != GamePhase.INGAME) {
            event.setRespawnLocation(lobby);
            if (phase() == GamePhase.ENDING) {
                Tasks.sync(plugin, () -> {
                    PlayerReset.reset(player, GameMode.ADVENTURE);
                    hotbar.giveHub(player);
                });
            }
            return;
        }
        if (round.isPlaying(player) && factionOf(player).isPresent()) {
            event.setRespawnLocation(map.overview());
            if (fighting()) {
                deployment.respawned(player);
            }
        } else {
            event.setRespawnLocation(map.spectatorSpawn());
            Tasks.sync(plugin, () -> round.watch(player));
        }
    }

    /** Below the map a fighter dies; anyone else is put back above it. */
    public void fell(Player player) {
        if (onField(player)) {
            player.damage(Float.MAX_VALUE, DamageSource.builder(DamageType.OUT_OF_WORLD).build());
        } else if (choosing(player)) {
            player.teleport(map.overview());
        } else if (round.isSpectator(player)) {
            player.teleport(map.spectatorSpawn());
        }
    }

    /**
     * The first end decided stands. The fight stops at once and the field holds it for {@code countdown.hold}, unless
     * the battle has not begun, before the round closes.
     */
    private void endRound(Optional<Faction> won, RoundEnd.Cause cause) {
        var end = new RoundEnd(won, cause);
        int holdTicks = loop == null ? 0 : config.holdSeconds() * TICKS_PER_SECOND;
        if (phase() != GamePhase.INGAME || !hold.decide(decision(end), tick, holdTicks)) {
            return;
        }
        winner = won;
        var sides = new LinkedHashMap<String, CombatAnalytics.Side>();
        for (var faction : Faction.values()) {
            sides.put(faction.key(), new CombatAnalytics.Side(humans(faction), bots.fielded(faction), reinforcements.left(faction)));
        }
        analytics.roundEnded(map.name(), botDifficulty.key(), won, sides);
        hold.close(tick).ifPresentOrElse(this::closeRound, () -> holdField(end, holdTicks));
    }

    private FieldHold.Decision decision(RoundEnd end) {
        var present = Set.copyOf(Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList());
        return FieldHold.Decision.of(end, roster, tally.awards(), present);
    }

    /**
     * Bolts in flight vanish, bots stop where they stand, guns and menus go, and everyone reads who won and why. The
     * round's clock and the places it keeps for those away stop as they would at the close, so no rejoin window runs
     * out on the decided result.
     */
    private void holdField(RoundEnd end, int holdTicks) {
        round.stop();
        presentation.close();
        bolts.clear();
        bots.halt();
        for (var player : round.players()) {
            player.closeInventory();
            lowerAim(player);
            player.getInventory().clear();
        }
        Bukkit.getOnlinePlayers().forEach(player -> showHold(player, end, holdTicks));
    }

    private void showHold(Player player, RoundEnd end, long ticksLeft) {
        var localized = messages(player);
        var details = endDetails(end, localized);
        var times = Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(ticksLeft * 50L), Duration.ofMillis(350));
        BlockcraftApi.get().notifications().important(player,
                Title.title(localized.get(end.holdTitleKey(), details), localized.get(end.holdReasonKey(), details), times));
    }

    private TagResolver endDetails(RoundEnd end, Messages localized) {
        return end.winner().map(faction -> TagResolver.resolver(factionName(faction, localized),
                Placeholder.component("loser", factionDisplay(faction.enemy(), localized)))).orElse(TagResolver.empty());
    }

    private void closeRound(FieldHold.Decision decision) {
        var end = decision.end();
        var won = end.winner();
        fighters.forEach((id, fighter) -> Optional.ofNullable(Bukkit.getPlayer(id)).ifPresent(player -> link.forget(player, fighter)));
        cleanUp();
        music.finish(won);
        won.ifPresent(faction -> {
            decision.winners().forEach(this::awardWin);
            if (summary.winnerNames().isEmpty()) {
                summary.defeatedBy(PlainTextComponentSerializer.plainText().serialize(factionDisplay(faction)));
            }
        });
        Bukkit.broadcast(Component.empty());
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get(end.key(), endDetails(end, localized));
        });
        PaperLanguage.broadcast(language -> {
            var localized = messages.forLanguage(language);
            return localized.get("round.totals",
                    Placeholder.component("kolonien", factionDisplay(Faction.KOLONIEN, localized)),
                    Formatter.number("kolonien-left", reinforcements.left(Faction.KOLONIEN)),
                    Placeholder.component("hegemonie", factionDisplay(Faction.HEGEMONIE, localized)),
                    Formatter.number("hegemonie-left", reinforcements.left(Faction.HEGEMONIE)));
        });
        Bukkit.broadcast(Component.empty());
        for (var player : Bukkit.getOnlinePlayers()) {
            deployment.reveal(player);
            lowerAim(player);
            player.setGlowing(false);
            if (!player.isDead()) {
                PlayerReset.reset(player, GameMode.ADVENTURE);
                player.teleport(lobby);
                hotbar.giveHub(player);
            }
        }
        fighters.values().forEach(fighter -> {
            fighter.choosing(Optional.empty());
            fighter.hero(Optional.empty());
        });
        decision.honours().forEach(this::payAward);
        tally.lines().forEach((id, line) -> Optional.ofNullable(Bukkit.getPlayer(id)).ifPresent(player -> {
            summary.note(player, messages(player).get("recap.battle", Formatter.number("points", line.points()),
                    Formatter.number("captures", line.count(RoundTally.Deed.CAPTURE))));
            line.standout().ifPresent(deed -> summary.note(player, messages(player).get(
                    "recap.deed." + deed.name().toLowerCase(Locale.ROOT), Formatter.number("count", line.count(deed)))));
        }));
        round.end();
        announce(decision.honours());
        career.close(tally.lines());
        refreshAll();
    }

    /** A vanished winner is paid like one who left, without the win effect that would show where they stand, and unnamed. */
    private void awardWin(UUID id) {
        var online = Bukkit.getPlayer(id);
        if (online == null) {
            summary.awardWin(id, Optional.ofNullable(shownOnLeaving.get(id)));
        } else if (BlockcraftApi.get().isVanished(online)) {
            summary.awardWin(id, Optional.empty());
        } else {
            summary.awardWin(online);
        }
    }

    /** A winner who left during the hold is paid as at a close without one, and the coins count toward their round. */
    private void payAward(RoundTally.Award award) {
        int coins = config.rewards().award();
        var id = award.winner();
        Optional.ofNullable(Bukkit.getPlayer(id)).ifPresentOrElse(player -> summary.awardCoins(player, coins),
                () -> summary.awardCoins(id, coins));
    }

    /**
     * Each winner under the name others see now, or saw last if they left during the hold. A vanished winner is not
     * named at all.
     */
    private void announce(List<RoundTally.Award> honours) {
        if (!honours.isEmpty()) {
            PaperLanguage.broadcast(language -> messages.forLanguage(language).get("awards.title"));
        }
        for (var award : honours) {
            var online = Bukkit.getPlayer(award.winner());
            var shown = online != null ? shownName(online) : Optional.ofNullable(shownOnLeaving.get(award.winner()));
            shown.ifPresent(name -> PaperLanguage.broadcast(language -> messages.forLanguage(language).get("awards." + award.key(),
                    Placeholder.unparsed("player", name), Formatter.number("value", award.value()))));
        }
        shownOnLeaving.clear();
    }

    private static Optional<String> shownName(Player player) {
        return BlockcraftApi.get().isVanished(player) ? Optional.empty() : Optional.of(player.getName());
    }

    private void cleanUp() {
        fieldObjectives.clear();
        Bukkit.getOnlinePlayers().forEach(BlockcraftApi.get().visuals()::clearAccent);
        intro.clear();
        if (loop != null) {
            loop.cancel();
            loop = null;
        }
        bolts.clear();
        glint.clear();
        effects.clear();
        distantBattle.clear();
        spectacle.clear();
        music.clear();
        radio.close();
        bots.clear();
        combat.clear();
        feedback.clear();
        objective.clear();
        minimap.clear();
        killFeed.clear();
        speeders.clear();
        battlefield.clear();
        support.clear();
        gadgets.clear();
        relic.clear();
        posts.clear();
        heroes.clear();
        Bukkit.getOnlinePlayers().forEach(this::releaseReinforcement);
        reinforcementUnits.roster().clear();
        fighters.values().forEach(fighter -> fighter.reinforcement(Optional.empty()));
        streaks.clear();
        strikesReady.clear();
        deployment.clear();
        presentation.close();
    }

    @Override
    public void close() {
        countdown.cancel();
        cleanUp();
        shownOnLeaving.clear();
        intro.close();
        round.stop();
        Bukkit.getOnlinePlayers().forEach(SternenfrontGame::endCooldowns);
    }

    /** Item cooldowns outlast the round for a player who stays on the server, which a restart used to clear. */
    private static void endCooldowns(Player player) {
        Arrays.stream(Ability.values()).forEach(ability -> player.setCooldown(ability.material(), 0));
        Arrays.stream(HeroAbility.values()).forEach(ability -> player.setCooldown(ability.material(), 0));
    }

    @Override
    public void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    private void show(Player player) {
        var icons = GameSidebar.icons(player);
        var messages = messages(player);
        var mapName = maps.chosenName().<Component>map(Component::text)
                .orElseGet(() -> messages.get("scoreboard.map-vote"));
        switch (phase()) {
            case LOBBY -> {
                var sections = new ArrayList<>(List.of(new GameSidebar.Section(messages.get("scoreboard.faction", icons),
                        GameSidebar.value(factionOf(player).map(faction -> factionDisplay(faction, messages)).orElseGet(() -> messages.get("scoreboard.no-faction"))))));
                if (botConfig.enabled()) {
                    sections.add(new GameSidebar.Section(messages.get("scoreboard.bots", icons), GameSidebar.value(leadingDifficulties(messages))));
                }
                sidebar.lobby(player, config.capacity(), mapName, sections);
            }
            case INGAME -> sidebar.hide(player);
            case ENDING -> sidebar.end(player, winner.map(faction -> factionDisplay(faction, messages)).stream().toList());
        }
    }

    /** What the bots' vote stands at: every difficulty that shares the most votes, or the configured one before any vote. */
    private Component leadingDifficulties(Messages messages) {
        var difficulties = List.of(BotDifficulty.values());
        long most = difficulties.stream().mapToLong(difficulty -> botDifficultyVotes.votes(Optional.of(difficulty))).max().orElse(0);
        var leading = most == 0 ? List.of(botConfig.difficulty())
                : difficulties.stream().filter(difficulty -> botDifficultyVotes.votes(Optional.of(difficulty)) == most).toList();
        return Component.join(JoinConfiguration.separator(messages.get("scoreboard.bots-tie")),
                leading.stream().map(difficulty -> messages.get("bot.difficulty." + difficulty.key() + ".name")).toList());
    }

    public int kills(Player player) {
        return fieldKills.getOrDefault(player.getUniqueId(), 0);
    }

    /**
     * A kill streak's reward: one orbital strike, thrown with Shift+F, kept until it is thrown or its bearer falls. The
     * round summary announces the streak itself.
     */
    private void earnStrike(Player killer) {
        if (!onField(killer)) {
            return;
        }
        strikesReady.add(killer.getUniqueId());
        BlockcraftApi.get().notifications().reward(killer, messages(killer).get("streak.earned", Formatter.number("kills", feel.orbitalStreak())));
    }

    /** A held right click aims a blaster and slows the walk; a long rifle walks slower still in its scope. */
    private void aim(Player player, Fighter fighter) {
        boolean aiming = aiming(player);
        boolean scoped = aiming && longRifleInHand(player);
        fighter.scoping(tick, scoped);
        slowForAim(player, aiming ? OptionalDouble.of((scoped ? feel.aim().scopedWalk() : feel.aim().walk()) - 1) : OptionalDouble.empty());
    }

    /** Whether {@code player} holds a blaster at the sights. */
    public boolean aiming(Player player) {
        var fighter = fighters.get(player.getUniqueId());
        return fighter != null && fighter.aimRaised() && !player.isInsideVehicle() && !lowered(player)
                && HotbarItem.of(player.getInventory().getItemInMainHand(), Blaster.class).isPresent();
    }

    /** Whether {@code player} aims a long rifle, and so looks through its scope. */
    public boolean scoped(Player player) {
        return aiming(player) && longRifleInHand(player);
    }

    public Handling.Posture posture(Player player) {
        return posture(player, aiming(player));
    }

    private Handling.Posture posture(Player player, boolean aiming) {
        boolean scoped = aiming && longRifleInHand(player);
        return WeaponHandling.posture(player, aiming, scoped ? fighter(player).scopedTicks(tick) : OptionalInt.empty());
    }

    private static boolean longRifleInHand(Player player) {
        return HotbarItem.of(player.getInventory().getItemInMainHand(), Blaster.class).filter(Blaster::isLongRifle).isPresent();
    }

    private static void slowForAim(Player player, OptionalDouble change) {
        var speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        var current = Optional.ofNullable(speed.getModifier(AIM)).map(AttributeModifier::getAmount);
        if (current.isEmpty() && change.isEmpty() || current.isPresent() && change.isPresent() && current.get() == change.getAsDouble()) {
            return;
        }
        AttributeScale.remove(player, Attribute.MOVEMENT_SPEED, AIM);
        change.ifPresent(amount -> AttributeScale.apply(player, Attribute.MOVEMENT_SPEED, AIM, amount));
    }

    void lowerAim(Player player) {
        slowForAim(player, OptionalDouble.empty());
    }

    private Component factionDisplay(Faction faction) {
        return factionDisplay(faction, messages);
    }

    private static Component factionDisplay(Faction faction, Messages messages) {
        return messages.get("faction." + faction.key() + ".name").colorIfAbsent(faction.text());
    }

    TagResolver factionName(Faction faction) {
        return factionName(faction, messages);
    }

    static TagResolver factionName(Faction faction, Messages localized) {
        return Placeholder.component("faction", factionDisplay(faction, localized));
    }

    private TagResolver className(Messages messages, Faction faction, CombatClass combatClass) {
        return Placeholder.component("class", messages.get(combatClass.messageKey(faction) + ".name"));
    }
}
