package me.blockcraft.sternenfront.bot;

import me.blockcraft.api.display.LocalizedText;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import net.kyori.adventure.text.Component;
import me.blockcraft.common.message.Messages;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAttributeModifiers;
import me.blockcraft.api.game.ShotEvent;
import me.blockcraft.api.replay.RecordedModel;
import me.blockcraft.sternenfront.appearance.RigBody;
import me.blockcraft.sternenfront.arena.FrontMap;
import me.blockcraft.api.item.Items;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.sternenfront.combat.Melee;
import me.blockcraft.sternenfront.config.SternenfrontConfig;
import me.blockcraft.sternenfront.game.Ability;
import me.blockcraft.sternenfront.game.BattlePlan;
import me.blockcraft.sternenfront.game.CombatClass;
import me.blockcraft.sternenfront.game.Faction;
import me.blockcraft.sternenfront.game.Gadgets;
import me.blockcraft.sternenfront.game.Heat;
import me.blockcraft.sternenfront.game.Loadouts;
import me.blockcraft.sternenfront.game.Spawn;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import me.blockcraft.sternenfront.game.WeaponHandling;
import me.blockcraft.sternenfront.hero.Sabers;
import me.blockcraft.sternenfront.hero.Hero;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class Bots implements Listener {

    private static final int THINK_TICKS = 4;
    private static final int ROUTE_TICKS = 20;
    private static final int AVOID_TICKS = 600;
    private static final int REGROUP_TICKS = 100;
    private static final double REGROUP_PACE = 0.5;
    private static final double RETREAT_SLACK = 2;
    private static final double BACK_REACH = 2;
    private static final int SOLO_TICKS = 200;
    private static final int TRAIL_STEPS = 24;
    private static final double TRAIL_STEP = 1.5;
    private static final double ASSAULT_REACH = 4;
    private static final double SUPPRESSING_SPREAD = 2.5;
    private static final double[] SECTORS = {0, 50, -50, 150};
    private static final int GUARD_SHIFT_TICKS = 300;
    private static final double PEEK_REACH = 3;
    private static final double WOUNDED_SHARE = 0.3;
    private static final int PRESS_TICKS = 100;
    private static final double EYE_HEIGHT = 1.6;
    private static final int PUSH_RETRY_TICKS = 200;
    private static final double PLAYER_IDLE_REACH = 3;
    /** A fallen bot keeps its side this long, for its bolts still in flight and its grenades still to go off. */
    private static final int IDENTITY_AFTER_DEATH_TICKS = 200;
    /** Inside the head and arm reach BetterModel gives a body, about 75 degrees either side, with room to spare. */
    private static final double FIRE_ARC_DEGREES = 60;
    /**
     * How far off the aim a bot's head, which its arms and gun follow, may still look when a bolt leaves. With the
     * body's arc it keeps the head inside the 75 degrees BetterModel lets it turn from the body, so the gun is drawn there.
     */
    private static final double GUN_ON_AIM_DEGREES = 15;
    private static final float TURN_TO_FIRE_DEGREES = 20;
    /** How far off its target a bot's aim may still be when it pulls the trigger. */
    private static final double ON_TARGET_DEGREES = 8;
    private static final double FLICK_OVERSHOOT_MAX_DEGREES = 6;
    /** A moving bot watches the post ahead within half this either side of its path, inside the 75 degrees its head turns. */
    private static final double LOOK_AHEAD_DEGREES = 120;
    private static final double BELOW_EYES = 0.2;
    /** A target that moved further than this in a tick was teleported, which no lead can follow. */
    private static final double TELEPORT_STEP = 1;
    private static final double SIDESTEP_MIN = 2;
    private static final double SIDESTEP_MAX = 3;
    private static final int SIDESTEP_TICKS = 20;
    /** How far a strafing bot strays from the spot it strafes round before it walks back. */
    private static final double STRAFE_LEASH = 4;
    /** A smart defender holds the enemy's route no nearer than this, past the doorway it stands in itself. */
    private static final double HELD_NEAREST = 6;
    private static final int HELD_TRIES = 4;
    private static final double HELD_SPOT = 1.5;
    /** How long after a hit or a near miss the analytics count a bot as under fire. */
    private static final int UNDER_FIRE_TICKS = 40;
    private static final Set<String> KEEP_RUNNING = Set.of("fall-back", "to-medic", "retreat-wounded", "bound");
    private static final Set<String> ON_ROUTE = Set.of("bound", "flank", "regroup", "approach", "catch-up");
    private static final Set<String> TAKING_COVER = Set.of("hold-cover", "peek-from-cover", "retreat-wounded");
    private static final Set<String> STANDING_ALLOWED = Set.of("defend-peek", "fall-back", "rally", "turn-and-fire", "siege",
            "treat-patient");
    private static final Set<String> HOLDING_GROUND = Set.of("overwatch", "assault", "strafe-in-post", "defend-peek",
            "contest-owned-post", "hold-for-team");
    /**
     * A skeleton already stands 1.99 blocks. Any taller and the pathfinder plans three-high paths, so a larger class
     * stays at that height: about what a player of that class measures, and it still fits the wreck's corridors.
     */
    private static final double TALLEST_BODY_SCALE = 1;
    private static final List<CombatClass> ROTATION = List.of(CombatClass.SOLDIER, CombatClass.HEAVY, CombatClass.MEDIC,
            CombatClass.SCOUT);

    private static final class Soldier {
        private final int number;
        private final Faction faction;
        private final CombatClass role;
        private final Temperament temperament = new Temperament(ThreadLocalRandom.current().nextDouble(-1, 1));
        private Mob body;
        private TextDisplay nameplate;
        private Life life;
        private long deployAt;
        private Fireteam team;
        /** The post this bot stays to guard for its team, which a fresh deployment gives up. */
        private int guarding = -1;
        private double glanceYaw;
        private long hurtSoundUntil;
        private final BotNavigation navigation = new BotNavigation();
        private double misaimAngle;
        private boolean pressSpent;
        private long pushBlockedUntil;

        private Soldier(int number, Faction faction, CombatClass role) {
            this.number = number;
            this.faction = faction;
            this.role = role;
        }
    }

    /** Where a bot aims at its target or the spot it suppresses as of {@code taken}, and how far that spot moves a tick. */
    private record Sight(Vector point, Vector drift, long taken) {

        Vector at(long tick) {
            return point.clone().add(drift.clone().multiply(tick - taken));
        }
    }

    /** What a bot knows and means to do in one life, made afresh at each deployment so nothing carries over a death. */
    private static final class Life {
        private final Heat heat;
        private long protectedUntil;
        private UUID target;
        private long reactAt;
        private int objective = -1;
        private long soloUntil;
        private Location fallBackTo;
        private int bound = -1;
        private boolean boundDone;
        private Location boundFrom;
        private Location suppress;
        private long acquiredAt;
        private long glanceAt;
        private long shiftAt;
        private Location progress;
        private int stuckTicks;
        private Vector aim;
        private int burst;
        private long pauseUntil;
        private long healAt;
        private long hurtAt;
        private final Volley volley = new Volley();
        private Location lastSeen;
        private long seenUntil;
        /** Where this bot lost sight of an enemy that lived on, which it watches until {@code recheckUntil}. */
        private Location lostAt;
        private long recheckUntil;
        /** The point of the enemy's way in that a smart defender holds its aim on, found for its post from {@code heldFrom}. */
        private Vector held;
        private Vector heldFrom;
        private int heldFor = -1;
        private int waypoint;
        private Vector idleAim;
        private Sight sight;
        private boolean flicking;
        private Vector flick;
        private boolean moving;
        private final BotPatients patients = new BotPatients();
        private String activity = "deploy";
        private String navigationResult = "not-requested";
        private Location destination;
        private long navigatedAt;
        private final Map<Ability, Long> readyAt = new EnumMap<>(Ability.class);
        private Location cover;
        /** Cover this bot got stuck on the way to, which it passes over for the rest of its life. */
        private Location unreachedCover;
        private Location peek;
        private final CoverCycle coverCycle = new CoverCycle();
        /** Whether this bot, fit and in contact, fights from its cover at its profile's pace rather than hiding behind it. */
        private boolean fighting;
        private Location lastPeek;
        /** The shots this bot fired this peek at where its enemy ducked away. */
        private int peekSuppressShots;
        /** Cover this bot found no peek from, which it passes over while it knows of an enemy. */
        private Location blindCover;
        private long coverSeekAt;
        private long voiceAt;
        private Location heard;
        private long heardUntil;
        private final BotRecovery recovery = new BotRecovery();
        private final Suppression suppression = new Suppression();
        private final Stillness stillness = new Stillness(Stillness.REACH);
        private long pressUntil;
        private UUID attacker;
        private long attackedUntil;
        private Vector tracked;
        private long trackedAt;
        private final Stillness targetStillness = new Stillness(Stillness.REACH);
        /** How long the target has stood in one spot while this bot watched it. */
        private long targetStill;
        private int side = 1;
        private long sideUntil;
        /** Where a bot trading fire in the open stood when it began, which it strafes round. */
        private Location strafeSpot;
        private boolean sprinting;
        private long sprintedAt = Long.MIN_VALUE / 2;
        private boolean catchingVent;
        /** A bot falling back that stopped to fire at its pursuer stands until then, or until it fired its shots. */
        private long standUntil;
        private int standShots;
        private long standAgainAt;
        /** When this bot picked a player as its target, until its first shot at them; -1 otherwise. */
        private long firstSightAt = -1;
        private long underFireUntil;

        private Life(Heat heat, Location at, long tick, long protectedUntil) {
            this.heat = heat;
            this.protectedUntil = protectedUntil;
            acquiredAt = tick;
            glanceAt = tick;
            shiftAt = tick + GUARD_SHIFT_TICKS;
            progress = at.clone();
            aim = at.getDirection();
            healAt = tick;
            hurtAt = tick;
            navigatedAt = tick;
            voiceAt = tick;
        }
    }

    /** The class a faction lacks most, so each side fields the same mix whatever the other side's count. */
    static CombatClass infantryClass(List<CombatClass> fielded) {
        return ROTATION.stream().min(Comparator.comparingLong(role -> fielded.stream().filter(role::equals).count())).orElseThrow();
    }

    private final SternenfrontGame game;
    private final BotConfig config;
    private final WeaponHandling handling;
    private final List<Soldier> soldiers = new ArrayList<>();
    private final Map<UUID, Soldier> bodies = new HashMap<>();
    private final Map<UUID, Faction> identities = new HashMap<>();
    private final Map<UUID, Long> identitiesUntil = new HashMap<>();
    private final List<Fireteam> teams = new ArrayList<>();
    private final Map<UUID, Fireteam> squads = new HashMap<>();
    private final Map<UUID, Stillness> idlePlayers = new HashMap<>();
    private double sightShare = 1;
    private int nextNumber;
    private int nextTeam;
    private BotConfig.Tuning tuning;
    private long voiceAt;

    public Bots(SternenfrontGame game, BotConfig config) {
        this.game = game;
        this.config = config;
        handling = game.handling();
        tuning = config.profiles().get(config.difficulty());
        Bukkit.getPluginManager().registerEvents(this, game.plugin());
    }

    public void difficulty(BotDifficulty difficulty) {
        tuning = config.profiles().get(difficulty);
    }

    public Optional<Vector> aim(Entity entity) {
        var soldier = bodies.get(entity.getUniqueId());
        return soldier == null ? Optional.empty() : Optional.of(soldier.life.aim.clone());
    }

    /** Where a bot with a long rifle aims while an enemy is in its sights, as a player looks through the scope. */
    public Optional<Vector> sighting(Entity entity, long tick) {
        var soldier = bodies.get(entity.getUniqueId());
        return soldier != null && soldier.role.blaster(soldier.faction).isLongRifle() && soldier.life.target != null
                && tick < soldier.life.seenUntil ? Optional.of(soldier.life.aim.clone()) : Optional.empty();
    }

    /**
     * A bolt that hits a bot throws its aim off as a hit throws a player's: in the head as far as a fresh target does,
     * elsewhere {@code hit-flinch} of the way, so its next shots settle again.
     */
    public void hit(Entity entity, boolean headshot, long tick) {
        var soldier = bodies.get(entity.getUniqueId());
        if (soldier != null && soldier.life != null) {
            soldier.life.acquiredAt = BotAim.flinched(soldier.life.acquiredAt, tick, tuning.settleTicks(),
                    headshot ? 1 : config.shaken().hitFlinch());
            soldier.misaimAngle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
        }
    }

    /** An enemy bolt passed the bot {@code closeness} of the way from the edge of the near-miss radius to dead on. */
    public void passedBy(Entity entity, double closeness, long tick) {
        var soldier = bodies.get(entity.getUniqueId());
        if (soldier != null && soldier.life != null) {
            soldier.life.suppression.passed(closeness, tick, config.shaken());
            soldier.life.underFireUntil = tick + UNDER_FIRE_TICKS;
        }
    }

    public Optional<CombatClass> role(Entity entity) {
        return Optional.ofNullable(bodies.get(entity.getUniqueId())).map(soldier -> soldier.role);
    }

    /** Which of its faction's fireteams a bot fights in, counted from 0, and whether it leads that team. */
    public record Squad(int fireteam, boolean leads) { }

    public Optional<Squad> squad(Entity entity) {
        var soldier = bodies.get(entity.getUniqueId());
        if (soldier == null || soldier.team == null) {
            return Optional.empty();
        }
        var own = teams.stream().filter(team -> team.faction == soldier.faction).toList();
        return Optional.of(new Squad(own.indexOf(soldier.team), soldier.team.leader == soldier.number));
    }

    public double heat(Entity entity) {
        var soldier = bodies.get(entity.getUniqueId());
        return soldier == null ? 0 : soldier.life.heat.level();
    }

    /** The tick a living bot last pulled its trigger, long ago for one that has not fired. */
    public Optional<Long> lastShot(Entity entity) {
        return Optional.ofNullable(bodies.get(entity.getUniqueId())).map(soldier -> soldier.life.heat.lastShot());
    }

    public boolean venting(Entity entity, long tick) {
        var soldier = bodies.get(entity.getUniqueId());
        return soldier != null && soldier.life.heat.venting(tick);
    }

    public Optional<BotSnapshot> snapshot(Entity entity) {
        var soldier = bodies.get(entity.getUniqueId());
        if (soldier == null) {
            return Optional.empty();
        }
        var body = soldier.body;
        var at = body.getLocation();
        var box = body.getBoundingBox();
        var target = soldier.life.target == null ? null : Bukkit.getEntity(soldier.life.target);
        var patient = soldier.life.patients.selected() == null ? null : Bukkit.getEntity(soldier.life.patients.selected());
        var path = body.getPathfinder().getCurrentPath();
        var motion = new BotSnapshot.Motion(BotSnapshot.Point.of(at), BotSnapshot.Point.of(body.getVelocity()),
                List.of(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ()),
                at.getYaw(), at.getPitch(), body.getBodyYaw(), body.isOnGround(), body.isJumping(), body.isInWater(),
                body.getFallDistance(), body.getHealth());
        var decision = new BotSnapshot.Decision(soldier.life.activity, soldier.life.navigationResult, soldier.life.navigatedAt,
                BotSnapshot.Point.of(soldier.life.destination), soldier.life.objective,
                soldier.life.objective < 0 ? "" : game.map().posts().get(soldier.life.objective).key(), soldier.life.waypoint,
                soldier.life.stuckTicks, BotSnapshot.Point.of(soldier.life.progress), soldier.life.target,
                target == null ? null : BotSnapshot.Point.of(target.getLocation()),
                target != null && target.isValid() && target.getWorld().equals(body.getWorld()) && body.hasLineOfSight(target),
                BotSnapshot.Point.of(soldier.life.aim), BotSnapshot.Point.of(soldier.life.lastSeen),
                soldier.team == null ? -1 : soldier.team.id, soldier.guarding,
                soldier.life.reactAt, soldier.life.seenUntil, soldier.life.pauseUntil, soldier.life.volley.active(),
                BotSnapshot.Point.of(soldier.life.idleAim), soldier.life.patients.selected(),
                patient == null ? null : BotSnapshot.Point.of(patient.getLocation()),
                patient instanceof LivingEntity living ? living.getHealth() : -1);
        return Optional.of(new BotSnapshot(body.getUniqueId(), soldier.number, soldier.faction, soldier.role, motion,
                decision, new BotSnapshot.Path(body.getPathfinder().hasPath(), path != null && path.canReachFinalPoint(),
                path == null ? -1 : path.getNextPointIndex(), path == null ? List.of()
                : path.getPoints().stream().map(BotSnapshot.Point::of).toList()), tuning,
                soldier.life.heat.level(), soldier.life.heat.venting(game.tick())));
    }

    public boolean enabled() {
        return config.enabled();
    }

    public int fielded(Faction faction) {
        return (int) soldiers.stream().filter(soldier -> soldier.faction == faction).count();
    }

    public List<Mob> entities() {
        return bodies.values().stream().map(soldier -> soldier.body).filter(body -> body.isValid() && !body.isDead()).toList();
    }

    public Optional<Faction> faction(Entity entity) {
        return Optional.ofNullable(identities.get(entity.getUniqueId()));
    }

    public boolean protectedFromDamage(Entity entity) {
        var soldier = bodies.get(entity.getUniqueId());
        return soldier != null && game.tick() < soldier.life.protectedUntil;
    }

    public void fill() {
        for (var faction : Faction.values()) {
            boolean changed = false;
            int needed = config.needed(game.humans(faction));
            var factionSoldiers = soldiers.stream().filter(soldier -> soldier.faction == faction)
                    .sorted(Comparator.comparing((Soldier soldier) -> soldier.body != null).reversed()).toList();
            for (int index = needed; index < factionSoldiers.size(); index++) {
                var soldier = factionSoldiers.get(index);
                remove(soldier);
                soldiers.remove(soldier);
                changed = true;
            }
            for (int index = factionSoldiers.size(); index < needed; index++) {
                var fielded = soldiers.stream().filter(soldier -> soldier.faction == faction).map(soldier -> soldier.role).toList();
                soldiers.add(new Soldier(++nextNumber, faction, infantryClass(fielded)));
                changed = true;
            }
            if (changed) {
                regroup(faction);
            }
        }
    }

    /** Only the faction whose bots changed starts its fireteams afresh; the other keeps its leaders and objectives. */
    private void regroup(Faction faction) {
        teams.removeIf(team -> team.faction == faction);
        var members = soldiers.stream().filter(soldier -> soldier.faction == faction)
                .map(soldier -> new Fireteams.Member(soldier.number, soldier.role)).toList();
        for (var numbers : Fireteams.assign(members, config.squad().fireteamSize())) {
            var team = new Fireteam(nextTeam++, faction, numbers);
            teams.add(team);
            // A guard kept from the old teams could leave a new team with nobody free to lead it.
            members(team).forEach(soldier -> {
                soldier.team = team;
                soldier.guarding = -1;
            });
        }
    }

    /** How near a team must be to count as at its post; a held post reaches out to its lookouts, where its defenders stand. */
    private static double reach(FrontMap.PostSite post, boolean holding) {
        double reach = post.radius() + ASSAULT_REACH;
        if (!holding) {
            return reach;
        }
        var center = post.center().toVector();
        return post.routes().values().stream().flatMap(List::stream)
                .mapToDouble(route -> Fireteam.left(route.peek().toVector(), center) + ASSAULT_REACH).reduce(reach, Math::max);
    }

    private List<Soldier> members(Fireteam team) {
        return team.members.stream().flatMap(number -> soldiers.stream().filter(soldier -> soldier.number == number)).toList();
    }

    private static boolean deployed(Soldier soldier) {
        return soldier.body != null && soldier.body.isValid() && !soldier.body.isDead();
    }

    public void tick(long tick) {
        if (!enabled()) {
            return;
        }
        if (tick % 20 == 1) {
            fill();
            identitiesUntil.entrySet().removeIf(entry -> {
                if (tick < entry.getValue()) {
                    return false;
                }
                identities.remove(entry.getKey());
                return true;
            });
        }
        if (tick % ROUTE_TICKS == 0) {
            teams.forEach(team -> command(team, tick));
            adopt();
        }
        if (tick % THINK_TICKS == 0) {
            teams.forEach(this::mark);
        }
        for (var soldier : List.copyOf(soldiers)) {
            if (soldier.body == null) {
                if (tick >= soldier.deployAt) {
                    deploy(soldier, tick);
                }
                continue;
            }
            if (!soldier.body.isValid() || soldier.body.isDead()) {
                remove(soldier);
                soldier.deployAt = tick + game.config().respawn().seconds() * 20L;
                continue;
            }
            var labelAt = soldier.body.getLocation().add(0, soldier.body.getHeight() + 0.35, 0);
            LocalizedText.configure(soldier.nameplate, display -> {
                if (!display.getLocation().equals(labelAt)) display.teleport(labelAt);
            });
            soldier.life.heat.tick(tick);
            if (soldier.life.catchingVent) {
                catchVent(soldier.life, tick);
            }
            if (soldier.life.recovery.expired(game.map().outsideBattlefield(soldier.body.getLocation()), tick,
                    config.boundaryGraceTicks())) {
                soldier.body.setHealth(0);
                continue;
            }
            var regen = game.config().regen();
            if (tick % 20 == 0 && tick - soldier.life.hurtAt >= regen.delaySeconds() * 20L) {
                game.heal(soldier.body, regen.perSecond());
            }
            if (tick % THINK_TICKS == soldier.number % THINK_TICKS) {
                think(soldier, tick);
            }
            aim(soldier, tick);
            fireVolley(soldier, tick);
            soldier.body.lookAt(soldier.body.getEyeLocation().add(soldier.life.aim.clone().multiply(10)));
        }
    }

    /** Of the spawns a player of the bot's side could deploy at now, the one nearest its team's objective. */
    private Spawn start(Soldier soldier) {
        var headquarters = game.map().headquarters().get(soldier.faction).zone().getCenter();
        var legal = Stream.concat(Stream.of(new Objectives.Start(new Spawn.Headquarters(),
                        new BattlePlan.Point(headquarters.getX(), headquarters.getZ()))),
                game.posts().indices().stream().map(Spawn.Post::new).filter(post -> game.deployment().available(soldier.faction, post))
                        .map(post -> new Objectives.Start(post, point(game.map().posts().get(post.index()).center())))).toList();
        var objective = Optional.ofNullable(soldier.team).filter(team -> team.objective >= 0)
                .map(team -> point(game.map().posts().get(team.objective).center()));
        return Objectives.start(legal, objective);
    }

    private static BattlePlan.Point point(Location location) {
        return new BattlePlan.Point(location.getX(), location.getZ());
    }

    public Optional<Component> label(LivingEntity actor, Messages messages) {
        return nameRenderer(actor).map(render -> render.apply(messages));
    }

    public Optional<java.util.function.Function<Messages, Component>> nameRenderer(Entity actor) {
        return Optional.ofNullable(bodies.get(actor.getUniqueId())).map(soldier -> messages -> label(soldier, messages));
    }

    private static Component label(Soldier soldier, Messages messages) {
        return messages.get("bot.name",
                Placeholder.styling("tint", soldier.faction.text()),
                Placeholder.component("faction", messages.get("faction." + soldier.faction.key() + ".name")),
                Placeholder.component("role", messages.get(soldier.role.messageKey(soldier.faction) + ".name")),
                Formatter.number("number", soldier.number));
    }

    private void deploy(Soldier soldier, long tick) {
        var at = game.deployment().spot(soldier.faction, start(soldier));
        var mob = at.getWorld().spawn(at, Skeleton.class, skeleton -> {
            skeleton.setPersistent(false);
            skeleton.setPersistenceRequired(true);
            skeleton.setCanPickupItems(false);
            skeleton.setShouldBurnInDay(false);
            skeleton.setSilent(true);
            RecordedModel.mark(skeleton, RigBody.of(soldier.faction, soldier.role).family());

            var stats = game.config().stats(soldier.faction, soldier.role);
            skeleton.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.health());
            skeleton.setHealth(stats.health());
            skeleton.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(128);
            skeleton.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.25);
            Loadouts.fit(skeleton, stats.speed(), Math.min(stats.scale(), TALLEST_BODY_SCALE));
            skeleton.getAttribute(Attribute.STEP_HEIGHT).setBaseValue(config.stepHeight());
            var equipment = skeleton.getEquipment();
            equipment.setItemInMainHand(game.loadouts().blaster(soldier.role.blaster(soldier.faction)));
            equipment.setHelmet((soldier.faction == Faction.KOLONIEN ? PackModel.STERNENFRONT_HELMET_KOLONIEN
                    : PackModel.STERNENFRONT_HELMET_HEGEMONIE).item().build());
            equipment.setChestplate(armour(Material.LEATHER_CHESTPLATE, soldier.faction));
            equipment.setLeggings(armour(Material.LEATHER_LEGGINGS, soldier.faction));
            equipment.setBoots(armour(Material.LEATHER_BOOTS, soldier.faction));
            equipment.setItemInMainHandDropChance(0);
            equipment.setHelmetDropChance(0);
            equipment.setChestplateDropChance(0);
            equipment.setLeggingsDropChance(0);
            equipment.setBootsDropChance(0);
        });
        Bukkit.getMobGoals().removeAllGoals(mob);
        soldier.body = mob;
        soldier.nameplate = LocalizedText.spawn(at.clone().add(0, mob.getHeight() + 0.35, 0),
                language -> label(soldier, game.messages().forLanguage(language)), display -> {
                    display.setBillboard(Display.Billboard.CENTER);
                    display.setShadowed(true);
                    display.setTeleportDuration(1);
                }, viewer -> viewer.canSee(mob));

        soldier.life = new Life(new Heat(game.config().heat()), at, tick,
                tick + game.config().respawn().protectionSeconds() * 20L);
        soldier.guarding = -1;
        bodies.put(mob.getUniqueId(), soldier);
        identities.put(mob.getUniqueId(), soldier.faction);
        game.analytics().botDeployed(mob, soldier.role);
    }

    private static ItemStack armour(Material material, Faction faction) {
        var item = Items.of(material).color(faction.armour()).hideAttributes().edit(meta -> meta.setUnbreakable(true)).build();
        item.setData(DataComponentTypes.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.itemAttributes().build());
        return item;
    }

    private void think(Soldier soldier, long tick) {
        var mob = soldier.body;
        var here = mob.getLocation();
        forgetGone(soldier);
        var blaster = soldier.role.blaster(soldier.faction);
        var stats = game.config().stats(blaster);
        double sight = (blaster.isLongRifle() ? config.marksman().sightRange() : config.range()) * sightShare;
        double reach = Math.max(sight, stats.range());
        var visible = game.combatants().stream()
                .filter(other -> game.hittable(soldier.faction, other))
                .filter(other -> here.getWorld().equals(other.getWorld()))
                .filter(other -> attackedBy(soldier, other, tick)
                        ? here.distanceSquared(other.getLocation()) <= reach * reach
                        : here.distanceSquared(other.getLocation()) <= sight * sight
                        && (other.getUniqueId().equals(soldier.life.target) && tick <= soldier.life.seenUntil
                        || BotSight.sees(soldier.life.aim, other.getEyeLocation().toVector().subtract(mob.getEyeLocation().toVector()), config.visionAngle())))
                .filter(other -> sees(mob, other)).toList();
        var focus = tuning.smart() && soldier.team != null ? soldier.team.focus : null;
        var chosen = BotTargeting.choose(visible.stream().map(other -> new BotTargeting.Target(other.getUniqueId(),
                here.distanceSquared(other.getLocation()), attackedBy(soldier, other, tick)
                || other.getUniqueId().equals(focus))).toList(), soldier.life.target);
        var target = visible.stream().filter(other -> chosen.filter(other.getUniqueId()::equals).isPresent()).findFirst();
        game.analytics().botLived(soldier.role, THINK_TICKS, target.isPresent(),
                tick >= soldier.life.reactAt && !soldier.life.heat.venting(tick), BotAim.moving(false, mob.getVelocity()),
                tick - soldier.life.heat.lastShot(), tick < soldier.life.underFireUntil);
        soldier.life.idleAim = null;
        soldier.life.sight = null;
        dropSprint(soldier, target.isPresent(), tick);
        if (target.isPresent()) {
            var enemy = target.get();
            if (!enemy.getUniqueId().equals(soldier.life.target)) {
                pick(soldier, enemy.getUniqueId(), tick, reaction(soldier, enemy, tick));
                soldier.life.firstSightAt = enemy instanceof Player ? tick : -1;
                call(soldier, "contact", tick);
            }
            soldier.life.lastSeen = enemy.getLocation();
            soldier.life.seenUntil = tick + config.memoryTicks();
            soldier.life.suppress = null;
            var at = enemy.getLocation().toVector();
            var moved = soldier.life.tracked == null ? new Vector()
                    : at.clone().subtract(soldier.life.tracked).setY(0).multiply(1.0 / (tick - soldier.life.trackedAt));
            soldier.life.tracked = at;
            soldier.life.trackedAt = tick;
            soldier.life.targetStill = soldier.life.targetStillness.update(at, tick);
            var eye = mob.getEyeLocation();
            var chest = enemy.getLocation().add(0, enemy.getHeight() * 0.6, 0);
            var relative = (BotCover.blocked(eye, chest) ? enemy.getEyeLocation().subtract(0, BELOW_EYES, 0) : chest).toVector()
                    .subtract(eye.toVector());
            var drift = moved.lengthSquared() > TELEPORT_STEP * TELEPORT_STEP ? new Vector() : moved;
            var wanted = relative.clone().add(BotAim.lead(relative, drift, stats.speed(), tuning.aimLead()));
            var tracked = eye.toVector().add(wanted);
            double wobble = relative.length() * Math.tan(Math.toRadians(tuning.aimWobble()));
            if (wobble > 0) {
                var random = ThreadLocalRandom.current();
                tracked.add(new Vector(random.nextDouble(-wobble, wobble), random.nextDouble(-wobble, wobble),
                        random.nextDouble(-wobble, wobble)));
            }
            soldier.life.sight = new Sight(tracked, drift, tick);
            if (soldier.life.flicking) {
                soldier.life.flick = BotAim.overshoot(soldier.life.aim, wanted, tuning.flickOvershoot(), FLICK_OVERSHOOT_MAX_DEGREES);
                soldier.life.flicking = false;
            }
            if (tick >= soldier.life.reactAt && soldier.team != null && soldier.guarding < 0) {
                soldier.team.focus = enemy.getUniqueId();
            }
            if (tick >= soldier.life.reactAt && BotAim.onTarget(soldier.life.aim, wanted, ON_TARGET_DEGREES)) {
                fire(soldier, relative.length(), tick);
            }
        } else {
            soldier.life.flick = null;
            soldier.life.suppress = suppression(soldier, tick).orElse(null);
            if (soldier.life.suppress != null) {
                var wanted = soldier.life.suppress.toVector().subtract(mob.getEyeLocation().toVector());
                soldier.life.sight = new Sight(soldier.life.suppress.toVector(), new Vector(), tick);
                if (BotAim.onTarget(soldier.life.aim, wanted, ON_TARGET_DEGREES)) {
                    fire(soldier, wanted.length(), tick);
                }
            } else {
                soldier.life.volley.clear();
            }
            if (soldier.life.suppress != null) {
                soldier.life.idleAim = null;
            } else if (remembering(soldier, tick)) {
                var toward = soldier.life.lastSeen.clone().add(0, 1, 0).toVector().subtract(mob.getEyeLocation().toVector());
                if (toward.lengthSquared() > 0.01) {
                    soldier.life.idleAim = toward;
                }
            } else {
                if (soldier.life.target != null && soldier.life.lastSeen != null) {
                    soldier.life.lostAt = soldier.life.lastSeen;
                    soldier.life.recheckUntil = tick + config.recheckTicks();
                }
                soldier.life.target = null;
                soldier.life.lastSeen = null;
                var movement = mob.getVelocity().setY(0);
                soldier.life.moving = BotAim.moving(soldier.life.moving, movement);
                listen(soldier, here, tick);
                var team = soldier.team;
                var alert = team != null && team.threat != null && soldier.guarding < 0 ? team.threat
                        : tick < soldier.life.heardUntil ? soldier.life.heard
                        : !soldier.life.moving && tick < soldier.life.recheckUntil ? soldier.life.lostAt : null;
                if (alert != null) {
                    var toward = alert.clone().add(0, 1, 0).toVector().subtract(mob.getEyeLocation().toVector());
                    if (toward.lengthSquared() > 0.01) {
                        soldier.life.idleAim = toward;
                    }
                } else {
                    glance(soldier, tick);
                    if (soldier.life.moving) {
                        var ahead = soldier.life.objective < 0 ? movement
                                : game.map().posts().get(soldier.life.objective).center().toVector().subtract(mob.getEyeLocation().toVector()).setY(0);
                        if (ahead.lengthSquared() < 1 || ahead.lengthSquared() > sight * sight
                                || !BotSight.sees(movement, ahead, LOOK_AHEAD_DEGREES)) {
                            ahead = movement;
                        }
                        soldier.life.idleAim = ahead.rotateAroundY(Math.toRadians(soldier.glanceYaw / 2));
                    } else if (soldier.life.objective >= 0 && tuning.smart()
                            && (soldier.life.activity.equals("lookout") || soldier.life.activity.equals("defend-peek"))
                            && heldAngle(soldier, mob.getEyeLocation()).isPresent()) {
                        soldier.life.idleAim = soldier.life.held.clone().subtract(mob.getEyeLocation().toVector());
                    } else if (soldier.life.objective >= 0) {
                        var watched = soldier.life.activity.equals("lookout")
                                ? game.map().headquarters().get(soldier.faction.enemy()).zone().getCenter()
                                : game.map().posts().get(soldier.life.objective).center().toVector();
                        var ahead = watched.subtract(mob.getEyeLocation().toVector()).setY(0);
                        if (ahead.lengthSquared() > 0.01) {
                            soldier.life.idleAim = ahead.rotateAroundY(Math.toRadians(soldier.glanceYaw));
                        }
                    }
                }
            }
        }
        if (soldier.role == CombatClass.MEDIC) {
            support(soldier, tick);
        }
        useAbility(soldier, target, tick);
        boolean standOver = soldier.life.standUntil > 0 && (tick >= soldier.life.standUntil || target.isEmpty());
        if (standOver) {
            soldier.life.standUntil = 0;
        }
        // A peek lasts less than a route check, so a bot fighting from cover takes its next turn as soon as it is due.
        boolean coverTurn = soldier.life.fighting && (soldier.life.coverCycle.due(tick)
                || soldier.life.coverCycle.underway() && !mob.getPathfinder().hasPath());
        if (standOver || coverTurn || (tick - soldier.number % THINK_TICKS) % ROUTE_TICKS == 0) {
            navigate(soldier, target, tick);
        }
    }

    /**
     * A bot that has arrived, or sees an enemy with nowhere it must run to, stops sprinting at once rather than at its
     * next route check, so its gun comes up as soon as a player's would.
     */
    private void dropSprint(Soldier soldier, boolean enemyInSight, long tick) {
        var pathfinder = soldier.body.getPathfinder();
        if (!soldier.life.sprinting || pathfinder.hasPath() && !(enemyInSight && !keepsRunning(soldier, tick))) {
            return;
        }
        soldier.life.sprinting = false;
        soldier.life.sprintedAt = tick;
        var path = pathfinder.getCurrentPath();
        if (path != null) {
            pathfinder.moveTo(path, pace(soldier, config.squad().walkSpeed()));
        }
    }

    /**
     * Whether a bot runs on with its gun down past an enemy it sees: on its bound, falling back outnumbered, or to its medic
     * or cover while wounded or venting. Any other bot walks and fires.
     */
    private static boolean keepsRunning(Soldier soldier, long tick) {
        var activity = soldier.life.activity;
        return KEEP_RUNNING.contains(activity) || TAKING_COVER.contains(activity) && soldier.life.heat.venting(tick);
    }

    private static double pace(Soldier soldier, double speed) {
        return speed * (1 + (soldier.number * 7 % 9 - 4) * 0.015);
    }

    /**
     * Turns the aim each tick by a tick's share of a think's turn toward what the bot looks at, the spot moving on with a
     * moving target, so the head sweeps rather than jumping every think. A flick's overshoot comes first.
     */
    private void aim(Soldier soldier, long tick) {
        var life = soldier.life;
        if (life.sight == null) {
            if (life.idleAim != null) {
                life.aim = BotAim.turn(life.aim, life.idleAim, config.idleTurnDegrees());
            }
            return;
        }
        double degrees = tuning.trackingDegrees() / THINK_TICKS;
        if (life.flick != null) {
            boolean reached = life.aim.angle(life.flick) <= Math.toRadians(degrees);
            life.aim = BotAim.turn(life.aim, life.flick, degrees);
            if (reached) {
                life.flick = null;
            }
            return;
        }
        var wanted = life.sight.at(tick).subtract(soldier.body.getEyeLocation().toVector());
        if (wanted.lengthSquared() > 0.01) {
            life.aim = BotAim.turn(life.aim, wanted, degrees);
        }
    }

    /**
     * The nearest point of the enemy's routes into the bot's post that it sees from where it stands, at head height, which
     * a smart defender holds its aim on. It looks again only once the bot moves or changes post.
     */
    private Optional<Vector> heldAngle(Soldier soldier, Location eye) {
        var life = soldier.life;
        if (life.heldFor == life.objective && life.heldFrom != null && life.heldFrom.distanceSquared(eye.toVector()) <= HELD_SPOT * HELD_SPOT) {
            return Optional.ofNullable(life.held);
        }
        life.heldFor = life.objective;
        life.heldFrom = eye.toVector();
        double sight = config.range() * sightShare;
        life.held = game.map().posts().get(life.objective).routes().get(soldier.faction.enemy()).stream()
                .flatMap(route -> route.approach().stream())
                .map(point -> point.clone().add(0, EYE_HEIGHT, 0))
                .filter(point -> point.getWorld().equals(eye.getWorld()) && point.distanceSquared(eye) >= HELD_NEAREST * HELD_NEAREST
                        && point.distanceSquared(eye) <= sight * sight)
                .sorted(Comparator.comparingDouble(eye::distanceSquared)).limit(HELD_TRIES)
                .filter(point -> clearSight(eye, point)).findFirst().map(Location::toVector).orElse(null);
        return Optional.ofNullable(life.held);
    }

    private static boolean clearSight(Location from, Location to) {
        var direction = to.toVector().subtract(from.toVector());
        return from.getWorld().rayTraceBlocks(from, direction.clone().normalize(), direction.length(), FluidCollisionMode.NEVER, true) == null
                && !BotCover.blocked(from, to);
    }

    /** A target that died or left the field is gone, so nobody grenades or suppresses where it fell. */
    private void forgetGone(Soldier soldier) {
        if (soldier.life.target != null && !(Bukkit.getEntity(soldier.life.target) instanceof LivingEntity remembered
                && remembered.isValid() && game.hittable(soldier.faction, remembered))) {
            soldier.life.target = null;
            soldier.life.lastSeen = null;
            soldier.life.seenUntil = 0;
        }
    }

    /**
     * How long a bot takes to turn on a fresh enemy: half as long for one that shot it and, for a smart bot, a share of it
     * for one showing itself again where it lost one.
     */
    private int reaction(Soldier soldier, LivingEntity enemy, long tick) {
        int reaction = attackedBy(soldier, enemy, tick) ? tuning.reactionTicks() / 2 : tuning.reactionTicks();
        var lost = soldier.life.lostAt;
        double reach = config.smart().repeekReach();
        boolean repeek = tuning.smart() && lost != null && tick < soldier.life.recheckUntil
                && lost.getWorld().equals(enemy.getWorld()) && lost.distanceSquared(enemy.getLocation()) <= reach * reach;
        return repeek ? (int) Math.round(reaction * config.smart().repeekReaction()) : reaction;
    }

    /** Vanilla sight passes through the colliders of solid furniture, which stop bolts. */
    private static boolean sees(Mob mob, LivingEntity other) {
        return mob.hasLineOfSight(other) && !BotCover.blocked(mob.getEyeLocation(), other.getEyeLocation());
    }

    /** A bot hears the nearest enemy sprinting within {@code footstep-range}; one walking or crouching goes unheard. */
    private void listen(Soldier soldier, Location here, long tick) {
        double range = config.footstepRange();
        game.combatants().stream().filter(other -> game.hittable(soldier.faction, other))
                .filter(other -> other.getWorld().equals(here.getWorld()) && other.getLocation().distanceSquared(here) <= range * range)
                .filter(other -> other instanceof Player player ? player.isSprinting()
                        : Optional.ofNullable(bodies.get(other.getUniqueId())).filter(bot -> bot.life.sprinting).isPresent())
                .min(Comparator.comparingDouble(other -> other.getLocation().distanceSquared(here)))
                .ifPresent(other -> {
                    soldier.life.heard = other.getLocation();
                    soldier.life.heardUntil = tick + config.alarmTicks();
                });
    }

    private static boolean attackedBy(Soldier soldier, Entity other, long tick) {
        return other.getUniqueId().equals(soldier.life.attacker) && tick <= soldier.life.attackedUntil;
    }

    /** Each member watches its own side of the team, the last one behind it; a guard looks all round. */
    private static void glance(Soldier soldier, long tick) {
        if (tick < soldier.life.glanceAt) {
            return;
        }
        var random = ThreadLocalRandom.current();
        int slot = soldier.guarding >= 0 || soldier.team == null ? random.nextInt(SECTORS.length)
                : soldier.team.members.indexOf(soldier.number) % SECTORS.length;
        soldier.glanceYaw = SECTORS[slot] + random.nextDouble(-35, 35);
        soldier.life.glanceAt = tick + 30 + random.nextInt(50);
    }

    /**
     * Where a bot fires to keep the enemy's heads down, if it can: an overwatching one while the other element bounds,
     * and a smart one out at its peek at an enemy that ducked away.
     */
    private Optional<Location> suppression(Soldier soldier, long tick) {
        var team = soldier.team;
        boolean overwatching = team != null && team.threat != null && soldier.guarding < 0 && team.flanker != soldier.number
                && team.bounding.moving() != Bounding.NONE && !team.moves(soldier.number);
        boolean fromPeek = BotTactics.suppressesFromPeek(tuning.smart(), soldier.life.fighting && soldier.life.coverCycle.peeking(),
                remembering(soldier, tick), soldier.life.peekSuppressShots, config.peeking().suppressShots());
        if (!overwatching && !fromPeek || tick < soldier.life.reactAt) {
            return Optional.empty();
        }
        var at = (remembering(soldier, tick) ? soldier.life.lastSeen : team.threat).clone().add(0, 1.2, 0);
        double range = game.config().stats(soldier.role.blaster(soldier.faction)).range();
        var eye = soldier.body.getEyeLocation();
        return at.getWorld().equals(eye.getWorld()) && eye.distanceSquared(at) <= range * range && BotCover.suppressible(eye, at)
                ? Optional.of(at) : Optional.empty();
    }

    /** At most one ability a think, the first in the class's own order whose moment has come. */
    private void useAbility(Soldier soldier, Optional<LivingEntity> target, long tick) {
        var mob = soldier.body;
        for (var ability : soldier.role.abilities(soldier.faction)) {
            if (tick < soldier.life.readyAt.getOrDefault(ability, 0L)) {
                continue;
            }
            boolean used = switch (ability) {
                case SIEGE_MODE -> siege(soldier, target, tick);
                case MINING_CHARGE -> lob(soldier, target, tick, game.config().miningCharge(),
                        direction -> game.gadgets().throwCharge(mob, soldier.faction, direction, tuning.damageScale(), tick));
                case GRENADE -> lob(soldier, target, tick, game.config().grenade(),
                        direction -> game.gadgets().throwGrenade(mob, soldier.faction, direction, tuning.damageScale(), tick));
                case SHIELD_WALL -> wall(soldier, target, tick);
                default -> false;
            };
            if (used) {
                soldier.life.readyAt.put(ability, tick + game.config().cooldownTicks(ability));
                return;
            }
        }
    }

    /** A heavy holding open ground under fire puts up a wall between its team and the enemy. */
    private boolean wall(Soldier soldier, Optional<LivingEntity> target, long tick) {
        var mob = soldier.body;
        var threat = target.map(LivingEntity::getLocation).or(() -> remembering(soldier, tick) ? Optional.of(soldier.life.lastSeen)
                : Optional.ofNullable(soldier.team == null ? null : soldier.team.threat));
        if (threat.isEmpty() || !threat.get().getWorld().equals(mob.getWorld())) {
            return false;
        }
        boolean holdingGround = HOLDING_GROUND.contains(soldier.life.activity);
        var toward = threat.get().toVector().subtract(mob.getLocation().toVector()).setY(0);
        if (!BotTactics.raisesWall(holdingGround, soldier.life.cover != null, toward.length())
                || !game.gadgets().raiseWall(mob, soldier.faction, toward, tick)) {
            return false;
        }
        soldier.life.protectedUntil = 0;
        mob.swingMainHand();
        call(soldier, "cover", tick);
        return true;
    }

    private boolean siege(Soldier soldier, Optional<LivingEntity> target, long tick) {
        var mob = soldier.body;
        var here = mob.getLocation();
        double range = game.config().stats(soldier.role.blaster(soldier.faction)).range();
        boolean inRange = target.filter(enemy -> tick >= soldier.life.reactAt)
                .filter(enemy -> here.distanceSquared(enemy.getLocation()) <= range * range).isPresent();
        if (!BotTactics.sieges(holdingPost(soldier, here), inRange, soldier.life.heat.venting(tick), wounded(mob))
                || !game.gadgets().siege(mob, soldier.faction, tick)) {
            return false;
        }
        mob.getPathfinder().stopPathfinding();
        return true;
    }

    private boolean holdingPost(Soldier soldier, Location here) {
        if (soldier.life.objective < 0) {
            return false;
        }
        var post = game.map().posts().get(soldier.life.objective);
        var routes = post.routes().get(soldier.faction);
        return post.contains(here) || game.posts().owner(soldier.life.objective).filter(soldier.faction::equals).isPresent()
                && here.distanceSquared(routes.get(soldier.navigation.route()).peek()) <= PEEK_REACH * PEEK_REACH;
    }

    /**
     * Lobs an explosive at an enemy dug in where blaster fire cannot reach it, or for a smart bot one camping in one spot,
     * as {@code toss} throws it.
     */
    private boolean lob(Soldier soldier, Optional<LivingEntity> target, long tick, SternenfrontConfig.Grenade stats,
                        Predicate<Vector> toss) {
        var mob = soldier.body;
        var aimedAt = target.filter(enemy -> tick >= soldier.life.reactAt).map(LivingEntity::getLocation)
                .or(() -> target.isEmpty() && tick <= soldier.life.seenUntil ? Optional.ofNullable(soldier.life.lastSeen) : Optional.empty());
        if (aimedAt.isEmpty()) {
            return false;
        }
        var at = aimedAt.get();
        boolean dugIn = target.isEmpty() || game.map().posts().stream().anyMatch(post -> post.contains(at))
                || tuning.smart() && soldier.life.targetStill >= config.smart().campTicks();
        if (!BotTactics.throwsAt(dugIn, mob.getLocation().distance(at), stats.radius())) {
            return false;
        }
        soldier.life.protectedUntil = 0;
        mob.swingMainHand();
        return toss.test(BotTactics.lob(at.toVector().subtract(mob.getEyeLocation().toVector()), stats.throwSpeed(),
                Gadgets.GRENADE_LIFT, stats.fuseTicks()));
    }

    private static boolean wounded(LivingEntity body) {
        return body.getHealth() < body.getAttribute(Attribute.MAX_HEALTH).getValue() * WOUNDED_SHARE;
    }

    /** Whether a smart bot fit to fight walks in on the enemy it sees, wounded or venting and so slow to answer. */
    private boolean pushesWeakened(Soldier soldier, Optional<LivingEntity> target, boolean wounded, long tick) {
        if (!tuning.smart() || target.isEmpty() || wounded || tick < soldier.life.reactAt || soldier.life.heat.venting(tick)) {
            return false;
        }
        var enemy = target.get();
        double distance = enemy.getLocation().distance(soldier.body.getLocation());
        return distance > PEEK_REACH && distance <= config.smart().pushRange() && (wounded(enemy)
                || (enemy instanceof Player player ? game.fighter(player).heat().venting(tick) : venting(enemy, tick)));
    }

    private void command(Fireteam team, long tick) {
        var everyone = members(team);
        for (var soldier : everyone) {
            if (soldier.guarding >= 0 && game.posts().owner(soldier.guarding).filter(team.faction::equals).isEmpty()) {
                soldier.guarding = -1;
            }
        }
        team.outnumberedAt = everyone.stream().filter(Bots::deployed).map(soldier -> soldier.guarding).filter(post -> post >= 0)
                .distinct().filter(post -> odds(team.faction, game.map().posts().get(post).center()).outnumbered())
                .collect(Collectors.toUnmodifiableSet());
        var squad = everyone.stream().filter(Bots::deployed).filter(soldier -> soldier.guarding < 0).toList();
        if (squad.isEmpty()) {
            team.leader = -1;
            team.trail.clear();
            team.following = null;
            return;
        }
        var leader = lead(team, squad);
        var at = leader.body.getLocation();
        int previous = team.objective;
        var order = followed(team, at, tick);
        team.following = order.map(Order::player).orElse(null);
        int next = order.map(Order::post).orElseGet(() -> objectiveFor(team, at, tick));
        if (next != previous) {
            if (previous >= 0) {
                call(leader, "advance", tick);
            }
            if (previous >= 0 && game.posts().owner(previous).filter(team.faction::equals).isPresent()
                    && everyone.stream().noneMatch(soldier -> soldier.guarding >= 0 && deployed(soldier))
                    && soldiers.stream().noneMatch(soldier -> soldier.faction == team.faction && soldier.guarding == previous && deployed(soldier))) {
                Fireteams.guard(squad.stream().map(soldier -> new Fireteams.Member(soldier.number, soldier.role)).toList(), leader.number)
                        .ifPresent(number -> squad.stream().filter(soldier -> soldier.number == number)
                                .forEach(soldier -> soldier.guarding = previous));
            }
            team.objective = next;
            team.route = ThreadLocalRandom.current().nextInt(64);
        }
        for (var soldier : squad) {
            objective(soldier, soldier.guarding < 0 ? team.objective : soldier.guarding, team.route);
        }
        var post = team.objective < 0 ? null : game.map().posts().get(team.objective);
        team.holding = post != null && game.posts().owner(team.objective).filter(team.faction::equals).isPresent();
        team.assaulting = post != null && Fireteam.left(at.toVector(), post.center().toVector()) <= reach(post, team.holding);
        var settings = config.squad();
        if (squad.stream().noneMatch(soldier -> soldier.number == team.flanker)) {
            team.flanker = -1;
        }
        var near = squad.stream().filter(soldier -> soldier.body.getLocation().distance(at) < settings.catchUpDistance()).toList();
        contact(team, near, tick);
        boolean alone = near.size() == 1 && everyone.stream().filter(soldier -> soldier.guarding < 0).count() > 1;
        boolean outnumbered = team.threat != null && odds(team.faction, at).outnumbered();
        team.outnumbered = outnumbered;
        boolean back = leader.life.fallBackTo == null || at.distanceSquared(leader.life.fallBackTo) <= BACK_REACH * BACK_REACH;
        switch (team.fallBack.update(outnumbered, alone, team.threat != null, back, tick, settings.fallBackTicks())) {
            case FALL_BACK -> {
                if (!team.fallingBack) {
                    call(leader, "cover", tick);
                }
                team.fallingBack = true;
            }
            case PUSH -> team.fallingBack = false;
            case GIVE_UP -> {
                team.fallingBack = false;
                team.avoid(team.objective, tick + AVOID_TICKS);
                team.objective = -1;
            }
        }
        boolean behind = !team.assaulting && team.threat == null && post != null && squad.stream().filter(soldier -> soldier != leader)
                .filter(soldier -> !wounded(soldier.body)).anyMatch(soldier -> place(leader, soldier, post) == Fireteam.Place.STRAGGLING);
        if (!behind) {
            team.waitingSince = -1;
        } else if (team.waitingSince < 0) {
            team.waitingSince = tick;
        }
        team.regrouping = behind && tick - team.waitingSince < REGROUP_TICKS;
    }

    /** Friends near {@code around} against the enemies there that one of those friends can see. */
    private Fireteams.Odds odds(Faction faction, Location around) {
        double range = config.squad().fallBackRange();
        var near = game.combatants().stream().filter(other -> other.getWorld().equals(around.getWorld())
                && other.getLocation().distanceSquared(around) <= range * range).toList();
        var friends = near.stream().filter(other -> game.factionOf(other).filter(faction::equals).isPresent()).toList();
        return new Fireteams.Odds(friends.size(), (int) near.stream().filter(other -> game.hittable(faction, other))
                .filter(enemy -> friends.stream().anyMatch(friend -> friend.hasLineOfSight(enemy))).count());
    }

    /** The post's nearest retreat point that brings the bot no nearer the enemy, so it never runs into them. */
    private Optional<Location> retreat(Soldier soldier, Location here, FrontMap.PostSite post, Location threat) {
        double exposure = here.distance(threat) - RETREAT_SLACK;
        return post.routes().get(soldier.faction).stream().map(FrontMap.Route::retreat)
                .filter(point -> point.distance(threat) >= exposure)
                .min(Comparator.comparingDouble(here::distanceSquared));
    }

    private Fireteam.Place place(Soldier leader, Soldier member, FrontMap.PostSite post) {
        var settings = config.squad();
        return Fireteam.place(leader.body.getLocation().toVector(), member.body.getLocation().toVector(), post.center().toVector(),
                settings.spacing(), settings.regroupDistance(), settings.catchUpDistance());
    }

    /** {@code squad} holds only the members near the leader; anyone further is still on the way and fights alone. */
    private void contact(Fireteam team, List<Soldier> squad, long tick) {
        team.threat = squad.stream().filter(soldier -> remembering(soldier, tick))
                .max(Comparator.comparingLong(soldier -> soldier.life.seenUntil)).map(soldier -> soldier.life.lastSeen.clone())
                .orElse(tick < team.alarmUntil ? team.alarm : null);
        if (team.threat == null) {
            team.contactSince = -1;
        } else if (team.contactSince < 0) {
            team.contactSince = tick;
        }
        if (team.threat == null || team.assaulting || team.objective < 0) {
            team.bounding.reset();
            team.flanker = -1;
            return;
        }
        var settings = config.squad();
        var routes = game.map().posts().get(team.objective).routes().get(team.faction).size();
        if (team.flanker < 0 && squad.size() >= 3 && routes > 1 && tick - team.contactSince >= settings.flankAfterTicks()) {
            squad.stream().filter(soldier -> soldier.number != team.leader).filter(soldier -> soldier.role == CombatClass.SCOUT).findFirst()
                    .or(() -> Optional.of(squad.getLast())).filter(soldier -> soldier.number != team.leader).ifPresent(flanker -> {
                        team.flanker = flanker.number;
                        flanker.life.objective = -1;
                        objective(flanker, team.objective, team.route + 1);
                        call(flanker, "advance", tick);
                    });
        }
        var bounders = squad.stream().filter(soldier -> soldier.number != team.flanker)
                .sorted(Comparator.comparing((Soldier soldier) -> soldier.number != team.leader)).toList();
        team.bounders = bounders.stream().map(soldier -> soldier.number).toList();
        var present = new boolean[2];
        bounders.forEach(soldier -> present[team.element(soldier.number)] = true);
        int moving = team.bounding.moving();
        boolean arrived = bounders.stream().filter(soldier -> team.element(soldier.number) == moving)
                .allMatch(soldier -> soldier.life.bound == team.bounding.bound() && soldier.life.boundDone);
        team.bounding.update(present, arrived, tick, settings.boundTicks());
    }

    private Soldier lead(Fireteam team, List<Soldier> squad) {
        var objective = team.objective < 0 ? null : game.map().posts().get(team.objective).center();
        int number = Fireteams.leader(squad.stream().map(soldier -> new Fireteams.Candidate(soldier.number, wounded(soldier.body),
                objective == null ? 0 : soldier.body.getLocation().distanceSquared(objective))).toList(), team.leader);
        if (number != team.leader) {
            team.leader = number;
            team.trail.clear();
            if (team.flanker == number) {
                team.flanker = -1;
            }
        }
        return squad.stream().filter(soldier -> soldier.number == number).findFirst().orElseThrow();
    }

    private void mark(Fireteam team) {
        leader(team).ifPresent(leader -> {
            var at = leader.body.getLocation();
            var last = team.trail.peekFirst();
            if (last == null || !last.getWorld().equals(at.getWorld()) || last.distance(at) >= TRAIL_STEP) {
                team.trail.addFirst(at);
                while (team.trail.size() > TRAIL_STEPS) {
                    team.trail.removeLast();
                }
            }
        });
    }

    private Optional<Soldier> leader(Fireteam team) {
        return members(team).stream().filter(soldier -> soldier.number == team.leader).filter(Bots::deployed)
                .filter(soldier -> soldier.guarding < 0).findFirst();
    }

    private record Order(UUID player, int post) { }

    /**
     * The order of the nearest player of the team's faction within reach of its leader who takes part in the round,
     * which the team takes as its own.
     */
    private Optional<Order> followed(Fireteam team, Location leader, long tick) {
        double range = config.squad().followRange();
        return game.combatants().stream().filter(Player.class::isInstance).map(Player.class::cast).filter(game::onField)
                .filter(player -> game.factionOf(player).filter(team.faction::equals).isPresent())
                .filter(player -> takingPart(player, tick))
                .filter(player -> player.getWorld().equals(leader.getWorld()) && player.getLocation().distanceSquared(leader) <= range * range)
                .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(leader)))
                .flatMap(player -> {
                    var post = game.deployment().postToHeadFor(player);
                    return post.isPresent() && !team.avoiding(post.getAsInt(), tick)
                            ? Optional.of(new Order(player.getUniqueId(), post.getAsInt())) : Optional.empty();
                });
    }

    /** Whether the player left a few blocks round one spot or fired within {@code idle-ticks}; one idle leads no team. */
    private boolean takingPart(Player player, long tick) {
        long still = idlePlayers.computeIfAbsent(player.getUniqueId(), ignored -> new Stillness(PLAYER_IDLE_REACH))
                .update(player.getLocation().toVector(), tick);
        return Math.min(still, tick - game.fighter(player).heat().lastShot()) < config.squad().idleTicks();
    }

    /**
     * A player's squad is the fireteam that last took their order. It stays theirs while no other team does, and
     * passes to the next team that takes their order once it follows someone else or nobody.
     */
    private void adopt() {
        squads.values().removeIf(team -> !teams.contains(team));
        teams.stream().filter(team -> team.following != null).sorted(Comparator.comparingInt(team -> team.id)).forEach(team -> {
            var current = squads.get(team.following);
            if (current == null || !team.following.equals(current.following)) {
                squads.put(team.following, team);
            }
        });
    }

    /** A bot's number and class, which name it on the HUD, and its body while it is deployed. */
    public record Squadmate(int number, CombatClass role, Optional<Mob> body) { }

    public Optional<Squadmate> squadmate(Entity entity) {
        return Optional.ofNullable(bodies.get(entity.getUniqueId()))
                .map(soldier -> new Squadmate(soldier.number, soldier.role, deployed(soldier) ? Optional.of(soldier.body) : Optional.empty()));
    }

    /** The bots of the player's squad, its leader first, or none before a fireteam took the player's order. */
    public List<Squadmate> squadmates(Player player) {
        var team = squads.get(player.getUniqueId());
        if (team == null) {
            return List.of();
        }
        return members(team).stream().sorted(Comparator.comparing((Soldier soldier) -> soldier.number != team.leader))
                .map(soldier -> new Squadmate(soldier.number, soldier.role, deployed(soldier) ? Optional.of(soldier.body) : Optional.empty()))
                .toList();
    }

    /** The other players whose squad is the same fireteam. */
    public List<UUID> squadPlayers(Player player) {
        var team = squads.get(player.getUniqueId());
        return team == null ? List.of() : squads.entrySet().stream()
                .filter(entry -> entry.getValue() == team && !entry.getKey().equals(player.getUniqueId()))
                .map(Map.Entry::getKey).toList();
    }

    private int objectiveFor(Fireteam team, Location from, long tick) {
        var enemy = game.map().headquarters().get(team.faction.enemy()).zone().getCenter();
        var choices = game.posts().indices().stream().filter(index -> !team.avoiding(index, tick)).map(index -> {
            var center = game.map().posts().get(index).center();
            return new Objectives.Post(index, hold(index, team.faction), from.distance(center),
                    Math.hypot(center.getX() - enemy.getX(), center.getZ() - enemy.getZ()),
                    (int) teams.stream().filter(other -> other != team && other.faction == team.faction && other.objective == index).count(),
                    game.posts().priority(index) ? game.config().acts().priorityPull() : 0);
        }).toList();
        return Objectives.choose(choices, team.objective, config.squad().switchMargin(), config.squad().reinforcePull()).orElse(-1);
    }

    private Objectives.Hold hold(int post, Faction faction) {
        if (game.posts().owner(post).filter(faction::equals).isEmpty()) {
            return Objectives.Hold.OPEN;
        }
        return game.posts().safe(post, faction) ? Objectives.Hold.HELD : Objectives.Hold.THREATENED;
    }

    private void objective(Soldier soldier, int next, int route) {
        if (next != soldier.life.objective) {
            soldier.life.waypoint = 0;
            if (next >= 0) {
                var post = game.map().posts().get(next);
                var routes = post.routes().get(soldier.faction);
                soldier.navigation.start(route, routes.size());
                soldier.life.waypoint = enterRoute(soldier, post, routes.get(soldier.navigation.route()));
            }
        }
        soldier.life.objective = next;
    }

    private int enterRoute(Soldier soldier, FrontMap.PostSite post, FrontMap.Route route) {
        var mob = soldier.body;
        mob.getPathfinder().stopPathfinding();
        return BotNavigation.enter(mob.getLocation().toVector(), post.center().toVector(),
                route.approach().stream().map(Location::toVector).toList(), point -> {
                    var path = mob.getPathfinder().findPath(point.toLocation(mob.getWorld()));
                    return path != null && path.canReachFinalPoint();
                });
    }

    private void navigate(Soldier soldier, Optional<LivingEntity> target, long tick) {
        var mob = soldier.body;
        var here = mob.getLocation();
        var post = soldier.life.objective < 0 ? null : game.map().posts().get(soldier.life.objective);
        boolean capturing = post != null && post.contains(here);
        var route = post == null ? null : post.routes().get(soldier.faction)
                .get(soldier.navigation.route());
        if (route != null && soldier.guarding >= 0 && soldier.team != null && soldier.team.outnumberedAt.contains(soldier.guarding)) {
            soldier.guarding = -1;
            call(soldier, "cover", tick);
        }
        boolean defending = route != null && soldier.guarding >= 0;
        var team = defending ? null : soldier.team;
        var leader = team == null ? Optional.<Soldier>empty() : leader(team);
        var settings = config.squad();
        var place = leader.filter(other -> other != soldier && post != null).map(other -> place(other, soldier, post))
                .orElse(Fireteam.Place.IN_COLUMN);
        boolean withTeam = place != Fireteam.Place.AWAY;
        boolean following = withTeam && leader.filter(other -> other != soldier).isPresent() && tick >= soldier.life.soloUntil;
        boolean flanking = team != null && team.flanker == soldier.number;
        boolean underFire = withTeam && team != null && team.threat != null && !team.assaulting;
        boolean bounding = underFire && !flanking && team.moves(soldier.number);
        if (bounding && soldier.life.bound != team.bounding.bound()) {
            soldier.life.bound = team.bounding.bound();
            soldier.life.boundDone = false;
            soldier.life.boundFrom = here.clone();
            soldier.life.cover = null;
            soldier.life.peek = null;
            soldier.life.coverCycle.reset();
            call(soldier, "advance", tick);
        }
        if (bounding && !soldier.life.boundDone && (capturing
                || Math.hypot(here.getX() - soldier.life.boundFrom.getX(), here.getZ() - soldier.life.boundFrom.getZ()) >= settings.boundDistance())) {
            soldier.life.boundDone = true;
        }
        boolean advancing = flanking || bounding && !soldier.life.boundDone;
        double speed = settings.walkSpeed();
        Location destination = null;
        String activity = "idle";
        boolean seekingPatient = false;
        var patient = soldier.role == CombatClass.MEDIC ? patient(soldier, tick, true) : Optional.<LivingEntity>empty();
        boolean wounded = wounded(mob);
        var threat = target.map(LivingEntity::getEyeLocation)
                .or(() -> remembering(soldier, tick) ? Optional.of(soldier.life.lastSeen.clone().add(0, EYE_HEIGHT, 0)) : Optional.empty())
                .or(() -> underFire ? Optional.of(team.threat.clone().add(0, EYE_HEIGHT, 0)) : Optional.empty());
        boolean teamFallsBack = team != null && post != null && team.fallingBack && withTeam && !flanking;
        var fallBack = teamFallsBack ? threat.or(() -> Optional.ofNullable(team.threat)).flatMap(enemy -> retreat(soldier, here, post, enemy))
                        .or(() -> Optional.ofNullable(soldier.life.fallBackTo))
                : Optional.<Location>empty();
        soldier.life.fallBackTo = fallBack.orElse(null);
        boolean pushing = team != null && team.holding && team.assaulting && withTeam && route != null && tick >= soldier.pushBlockedUntil
                && (team.threat != null || !game.posts().safe(soldier.life.objective, soldier.faction));
        boolean exposed = advancing || pushing || team != null && team.assaulting;
        boolean venting = soldier.life.heat.venting(tick);
        boolean fighting = config.peeking().coverRadius() > 0 && BotTactics.fightsFromCover(
                target.isPresent() || remembering(soldier, tick), !wounded && !venting, advancing || pushing || fallBack.isPresent());
        // A team taking a post fights from cover inside it, so nobody leaves the capture to hide.
        Predicate<Location> ground = fighting && team != null && team.assaulting && !team.holding && post != null
                ? post::contains : at -> true;
        var protectedPosition = threat.filter(enemy -> fallBack.isEmpty()
                        && (wounded || venting || fighting || !exposed && target.isEmpty()))
                .flatMap(enemy -> cover(soldier, enemy, tick, fighting, ground));
        if (threat.isEmpty()) {
            soldier.life.cover = null;
            soldier.life.peek = null;
            soldier.life.blindCover = null;
        }
        var medic = !wounded || team == null ? Optional.<Soldier>empty() : members(team).stream().filter(Bots::deployed)
                .filter(other -> other != soldier && other.role == CombatClass.MEDIC && other.guarding < 0)
                .filter(other -> other.body.getWorld().equals(mob.getWorld())
                        && other.body.getLocation().distance(here) < settings.catchUpDistance()).findFirst();
        if (game.gadgets().sieging(mob)) {
            activity = "siege";
            destination = here;
        } else if (fallBack.isPresent() && team.outnumbered && turnsOnPursuer(soldier, target.isPresent(), wounded, tick)) {
            activity = "turn-and-fire";
        } else if (fallBack.isPresent()) {
            activity = team.outnumbered ? "fall-back" : "rally";
            destination = fallBack.get();
            speed = settings.sprintSpeed();
        } else if (!defending && pushesWeakened(soldier, target, wounded, tick)) {
            activity = "push-weakened";
            destination = target.get().getLocation();
        } else if (defending && !game.posts().safe(soldier.life.objective, soldier.faction)
                && BotTactics.contests(protectedPosition.isPresent(), wounded, venting)) {
            activity = "contest-owned-post";
            destination = capturing ? here : route.capture();
        } else if (protectedPosition.isPresent() && (wounded || venting || patient.isEmpty())) {
            activity = soldier.life.coverCycle.peeking() ? "peek-from-cover" : wounded ? "retreat-wounded" : "hold-cover";
            destination = protectedPosition.get();
            // A bot fighting from cover walks between it and its peek with its gun up; only one hiding runs.
            speed = fighting ? settings.walkSpeed() : settings.sprintSpeed();
        } else if (wounded && team != null) {
            soldier.life.boundDone = true;
            speed = settings.sprintSpeed();
            if (medic.isPresent()) {
                activity = "to-medic";
                var at = medic.get().body.getLocation();
                destination = at.distance(here) > PEEK_REACH ? at : here;
            } else {
                activity = "recover";
                destination = post == null ? here : threat.flatMap(enemy -> retreat(soldier, here, post, enemy)).orElse(here);
            }
        } else if (patient.isPresent()) {
            seekingPatient = here.distanceSquared(patient.get().getLocation()) > 9 || !mob.hasLineOfSight(patient.get());
            activity = seekingPatient ? "follow-patient" : "treat-patient";
            destination = seekingPatient ? patient.get().getLocation() : here;
        } else if (defending) {
            activity = "defend-peek";
            if (tick >= soldier.life.shiftAt) {
                var routes = post.routes().get(soldier.faction);
                soldier.navigation.start(soldier.navigation.route() + 1, routes.size());
                route = routes.get(soldier.navigation.route());
                soldier.life.shiftAt = tick + GUARD_SHIFT_TICKS + ThreadLocalRandom.current().nextInt(GUARD_SHIFT_TICKS);
            }
            destination = strafeAround(soldier, here, route.peek(), target, tick);
        } else if (pushing) {
            activity = "push";
            destination = team.threat != null ? team.threat.clone() : route.capture();
            speed = settings.sprintSpeed();
        } else if (team != null && team.holding && team.assaulting && post != null) {
            activity = "lookout";
            var squad = members(team).stream().filter(Bots::deployed).filter(other -> other.guarding < 0).toList();
            var lookouts = post.routes().values().stream().flatMap(List::stream).map(FrontMap.Route::peek).toList();
            var enemy = game.map().headquarters().get(soldier.faction.enemy()).zone().getCenter();
            destination = strafeAround(soldier, here, lookouts.get(Fireteam.lookout(lookouts.stream().map(Location::toVector).toList(),
                    enemy, squad.indexOf(soldier))), target, tick);
        } else if (team != null && team.assaulting && post != null) {
            activity = target.isPresent() ? "strafe-in-post" : "assault";
            var squad = members(team).stream().filter(Bots::deployed).filter(other -> other.guarding < 0).toList();
            double angle = Math.PI * 2 * squad.indexOf(soldier) / Math.max(1, squad.size()) + team.id;
            var slot = post.center().clone().add(Math.cos(angle) * post.radius() * 0.45, 0, Math.sin(angle) * post.radius() * 0.45);
            destination = strafeAround(soldier, here, slot, target, tick);
            speed = capturing ? settings.walkSpeed() : settings.sprintSpeed();
        } else if (advancing && route != null) {
            activity = flanking ? "flank" : "bound";
            destination = along(soldier, here, post, route);
            speed = settings.sprintSpeed();
        } else if (underFire) {
            activity = "overwatch";
            destination = target.isEmpty() ? null : strafeAround(soldier, here, strafeSpot(soldier, here, activity), target, tick);
        } else if (place == Fireteam.Place.AHEAD && !flanking) {
            activity = "hold-for-team";
            destination = target.isEmpty() ? null : strafeAround(soldier, here, strafeSpot(soldier, here, activity), target, tick);
        } else if (following) {
            activity = "follow";
            var column = members(team).stream().filter(Bots::deployed).filter(other -> other.guarding < 0 && other != leader.get()).toList();
            int rank = column.indexOf(soldier);
            var lead = leader.get().body.getLocation();
            double gap = settings.spacing() * (rank + 1);
            var slot = Fireteam.behind(lead, team.trail, gap);
            // Aiming a step past its place while the leader walks keeps a member from arriving and halting every second.
            var aimed = BotAim.moving(false, leader.get().body.getVelocity()) ? Fireteam.behind(lead, team.trail, gap - TRAIL_STEP) : slot;
            destination = stagger(aimed, lead, rank % 2 == 0 ? 1 : -1);
            speed = Fireteam.followPace(Fireteam.left(here.toVector(), slot.toVector()), settings.spacing(),
                    settings.walkSpeed(), settings.sprintSpeed());
        } else if (team != null && team.regrouping && route != null && leader.filter(soldier::equals).isPresent()) {
            activity = "regroup";
            destination = along(soldier, here, post, route);
            speed = settings.walkSpeed() * REGROUP_PACE;
        } else if (route != null && !capturing && soldier.life.waypoint < route.approach().size()) {
            activity = leader.filter(other -> other != soldier).isPresent() ? "catch-up" : "approach";
            if (activity.equals("catch-up")) {
                speed = settings.sprintSpeed();
            }
            destination = along(soldier, here, post, route);
        } else if (post != null && !capturing) {
            activity = "capture";
            destination = route.capture();
        }
        long still = soldier.life.stillness.update(here.toVector(), tick);
        double sight = config.range() * sightShare;
        // A press that left the bot where it stood found no way through, so it gives up until the bot moves again.
        int standTicks = soldier.temperament.waiting(settings.standTicks(), config.timing().temperament());
        if (still < standTicks) {
            soldier.pressSpent = false;
        } else if (soldier.life.pressUntil > 0 && tick >= soldier.life.pressUntil) {
            soldier.pressSpent = true;
        }
        boolean pressing = tick < soldier.life.pressUntil || still >= standTicks && !soldier.pressSpent;
        var known = wounded || STANDING_ALLOWED.contains(activity) || !pressing
                ? Optional.<Location>empty()
                : threat.filter(at -> at.getWorld().equals(here.getWorld()) && at.distanceSquared(here) <= sight * sight);
        if (known.isPresent()) {
            if (tick >= soldier.life.pressUntil) {
                soldier.life.pressUntil = tick + PRESS_TICKS;
                call(soldier, "advance", tick);
            }
            activity = "press";
            destination = known.get().clone().subtract(0, EYE_HEIGHT, 0);
            speed = settings.sprintSpeed();
        } else {
            soldier.life.pressUntil = 0;
        }
        if (KEEP_RUNNING.contains(activity) && !KEEP_RUNNING.contains(soldier.life.activity)) {
            soldier.life.volley.clear();
        }
        if (!activity.equals("turn-and-fire")) {
            soldier.life.standUntil = 0;
            soldier.life.standShots = 0;
        }
        soldier.life.activity = activity;
        soldier.life.fighting = fighting && (activity.equals("hold-cover") || activity.equals("peek-from-cover"));
        soldier.life.destination = destination == null ? null : destination.clone();
        // A bot fighting from cover checks its route more often than every ROUTE_TICKS, which must not count as stuck sooner.
        long sinceNavigated = Math.min(ROUTE_TICKS, tick - soldier.life.navigatedAt);
        soldier.life.navigatedAt = tick;
        if (soldier.life.sprinting) {
            soldier.life.sprintedAt = tick;
        }
        soldier.life.sprinting = false;
        if (destination == null || !game.map().playArea().contains(destination.toVector())) {
            soldier.life.navigationResult = "no-destination";
            mob.getPathfinder().stopPathfinding();
            soldier.life.stuckTicks = 0;
            return;
        }
        boolean usingCover = protectedPosition.filter(destination::equals).isPresent();
        boolean arrived = usingCover
                ? BotCover.arrived(here, mob.getEyeLocation(), destination, threat.orElseThrow(), soldier.life.coverCycle.peeking())
                : here.distanceSquared(destination) <= 2.25;
        boolean keepingPace = activity.equals("follow") && BotAim.moving(false, leader.get().body.getVelocity());
        if (arrived && !seekingPatient && !keepingPace) {
            soldier.life.navigationResult = "arrived";
            mob.getPathfinder().stopPathfinding();
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
            return;
        }
        if (here.distanceSquared(soldier.life.progress) < 0.5) {
            soldier.life.stuckTicks += (int) sinceNavigated;
        } else {
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
        }
        if (soldier.life.stuckTicks >= 100 && (activity.equals("assault") || activity.equals("strafe-in-post")
                || activity.equals("to-medic") || activity.equals("push") || activity.equals("push-weakened")
                || activity.equals("lookout")
                || activity.equals("press") || activity.equals("overwatch") || activity.equals("hold-for-team"))) {
            if (activity.equals("push")) {
                soldier.pushBlockedUntil = tick + PUSH_RETRY_TICKS;
            }
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
        }
        // Cover or a patient out of reach is only given up for another, never the team's post.
        if (soldier.life.stuckTicks >= 100 && (TAKING_COVER.contains(activity) || activity.equals("follow-patient"))) {
            if (activity.equals("follow-patient")) {
                soldier.life.patients.giveUp(tick, config.medic().retryTicks());
            } else if (!soldier.life.coverCycle.peeking()) {
                soldier.life.unreachedCover = soldier.life.cover;
                soldier.life.cover = null;
            }
            soldier.life.peek = null;
            soldier.life.coverCycle.reset();
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
            mob.getPathfinder().stopPathfinding();
            soldier.life.navigationResult = "unreachable-" + activity;
            return;
        }
        if (soldier.life.stuckTicks >= 100 && activity.equals("follow")) {
            soldier.life.soloUntil = tick + SOLO_TICKS;
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
            mob.getPathfinder().stopPathfinding();
            soldier.life.navigationResult = "leave-column";
            return;
        }
        if (soldier.life.stuckTicks >= 100) {
            soldier.life.boundDone = true;
            boolean followingRoute = activity.equals("approach") || activity.equals("capture") || activity.equals("catch-up")
                    || activity.equals("bound") || activity.equals("flank")
                    || activity.equals("defend-peek") || activity.equals("contest-owned-post");
            if (followingRoute && soldier.navigation.retry(post.routes().get(soldier.faction).size())) {
                var alternate = post.routes().get(soldier.faction).get(soldier.navigation.route());
                soldier.life.waypoint = enterRoute(soldier, post, alternate);
                soldier.life.navigationResult = "retry-route";
            } else {
                abandon(soldier, tick);
                soldier.life.navigationResult = "abandon-route";
            }
            soldier.life.stuckTicks = 0;
            soldier.life.progress = here.clone();
            soldier.life.cover = null;
            soldier.life.peek = null;
            soldier.life.coverCycle.reset();
            mob.getPathfinder().stopPathfinding();
            return;
        }
        // A sprint keeps the gun down, so a bot with an enemy in sight walks to shoot unless it is running somewhere.
        if (target.isPresent() && !keepsRunning(soldier, tick)) {
            speed = Math.min(speed, settings.walkSpeed());
        }
        boolean accepted = mob.getPathfinder().moveTo(destination, pace(soldier, speed));
        soldier.life.navigationResult = accepted ? "accepted" : "unreachable";
        soldier.life.sprinting = accepted && speed > settings.walkSpeed();
    }

    /** Whether a bot falling back from a pursuer it sees stops to fire at it, or keeps on with a stand it began. */
    private boolean turnsOnPursuer(Soldier soldier, boolean pursued, boolean wounded, long tick) {
        var life = soldier.life;
        if (!pursued || wounded || life.heat.venting(tick)) {
            return false;
        }
        if (tick < life.standUntil) {
            return true;
        }
        var rules = config.retreatFire();
        if (tick < life.standAgainAt || ThreadLocalRandom.current().nextDouble() >= soldier.temperament.likelier(rules.chance())) {
            return false;
        }
        life.standUntil = tick + rules.maxTicks();
        life.standShots = rules.shots();
        life.standAgainAt = tick + rules.cooldownTicks();
        return true;
    }

    /** A follower's place a little to one side of the leader's steps, where it has ground and a clear line to them. */
    private Location stagger(Location slot, Location leader, int side) {
        var ahead = leader.toVector().subtract(slot.toVector()).setY(0);
        double offset = config.squad().stagger();
        if (offset <= 0 || ahead.lengthSquared() < 0.01) {
            return slot;
        }
        var aside = slot.clone().add(new Vector(-ahead.getZ(), 0, ahead.getX()).normalize().multiply(offset * side));
        var eye = new Vector(0, 1.5, 0);
        return game.map().playArea().contains(aside.toVector()) && BotCover.standingSpace(aside)
                && !BotCover.blocked(slot.clone().add(eye), aside.clone().add(eye)) ? aside : slot;
    }

    /**
     * A spot a few blocks to one side of {@code spot} across its line to {@code enemy}, swapping sides every second or two,
     * so a bot in the open with no cover near is no standing target. Stepping round one spot keeps it from circling.
     */
    private Optional<Location> sidestep(Soldier soldier, Location spot, LivingEntity enemy, long tick) {
        var random = ThreadLocalRandom.current();
        if (tick >= soldier.life.sideUntil) {
            soldier.life.side = -soldier.life.side;
            soldier.life.sideUntil = tick + random.nextInt(SIDESTEP_TICKS, 2 * SIDESTEP_TICKS + 1);
        }
        var toward = enemy.getLocation().toVector().subtract(spot.toVector()).setY(0);
        if (toward.lengthSquared() < 0.01) {
            return Optional.empty();
        }
        var across = new Vector(-toward.getZ(), 0, toward.getX()).normalize().multiply(random.nextDouble(SIDESTEP_MIN, SIDESTEP_MAX));
        soldier.body.getPathfinder().stopPathfinding();
        return IntStream.of(soldier.life.side, -soldier.life.side).mapToObj(side -> spot.clone().add(across.clone().multiply(side)))
                .filter(aside -> game.map().playArea().contains(aside.toVector()) && BotCover.standingSpace(aside))
                .filter(aside -> {
                    var path = soldier.body.getPathfinder().findPath(aside);
                    return path != null && path.canReachFinalPoint();
                }).findFirst();
    }

    /** A bot trading fire in the open near {@code spot} sidesteps round it, and walks back once it strayed too far. */
    private Location strafeAround(Soldier soldier, Location here, Location spot, Optional<LivingEntity> target, long tick) {
        return target.filter(enemy -> here.distanceSquared(spot) <= STRAFE_LEASH * STRAFE_LEASH)
                .flatMap(enemy -> sidestep(soldier, spot, enemy, tick)).orElse(spot);
    }

    /** Where a bot began {@code activity}, kept while it keeps on with it. */
    private static Location strafeSpot(Soldier soldier, Location here, String activity) {
        var life = soldier.life;
        if (life.strafeSpot == null || !life.activity.equals(activity) || !life.strafeSpot.getWorld().equals(here.getWorld())) {
            life.strafeSpot = here.clone();
        }
        return life.strafeSpot;
    }

    /** A bot that followed, covered or fought until now rejoins its route where it stands, not at a waypoint it left behind. */
    private Location along(Soldier soldier, Location here, FrontMap.PostSite post, FrontMap.Route route) {
        if (!ON_ROUTE.contains(soldier.life.activity)) {
            soldier.life.waypoint = enterRoute(soldier, post, route);
        }
        while (soldier.life.waypoint < route.approach().size() && here.distanceSquared(route.approach().get(soldier.life.waypoint)) < 9) {
            soldier.life.waypoint++;
        }
        return soldier.life.waypoint < route.approach().size() ? route.approach().get(soldier.life.waypoint) : route.capture();
    }

    private void abandon(Soldier soldier, long tick) {
        var team = soldier.team;
        if (soldier.guarding >= 0) {
            soldier.guarding = -1;
        } else if (team != null && team.leader == soldier.number) {
            team.avoid(soldier.life.objective, tick + AVOID_TICKS);
        }
        soldier.life.objective = -1;
    }

    private boolean remembering(Soldier soldier, long tick) {
        double stretch = config.timing().temperament();
        long allowance = soldier.life.cover == null ? 0 : Math.round((soldier.temperament.waiting(config.cover().holdTicks(), stretch)
                + soldier.temperament.exposed(config.cover().peekTicks(), stretch)) * (1 + config.timing().jitter())) + ROUTE_TICKS;
        return soldier.life.lastSeen != null && tick <= soldier.life.seenUntil + allowance;
    }

    /**
     * Where a bot behind cover from {@code threat} goes next: its cover, or the spot it peeks from. A bot {@code fighting}
     * takes only cover close by that it can peek from and keeps its profile's pace; any other holds whatever it finds.
     */
    private Optional<Location> cover(Soldier soldier, Location threat, long tick, boolean fighting, Predicate<Location> ground) {
        var mob = soldier.body;
        var life = soldier.life;
        var settings = config.cover();
        var peeking = config.peeking();
        double radius = fighting ? peeking.coverRadius() : settings.searchRadius();
        Predicate<Location> usable = ground.and(at -> life.blindCover == null || life.blindCover.distanceSquared(at) >= 2.25);
        if (life.cover == null || !BotCover.shields(life.cover, mob.getEyeHeight(), threat) || !ground.test(life.cover)) {
            life.cover = null;
            life.peek = null;
            life.coverCycle.reset();
            // An enemy on the move would send a bot from cover to cover, so between searches it fights where it stands.
            if (fighting && tick < life.coverSeekAt) {
                return Optional.empty();
            }
            life.coverSeekAt = tick + peeking.seekTicks();
            life.cover = findCover(soldier, threat, radius, usable).orElse(null);
            if (life.cover == null) {
                return Optional.empty();
            }
            call(soldier, "cover", tick);
        }
        if (life.heat.venting(tick) || wounded(mob)
                || life.coverCycle.peeking() && !BotCover.clearPeek(life.peek, mob.getEyeHeight(), threat)) {
            life.coverCycle.reset();
        }
        boolean out = life.coverCycle.peeking();
        boolean arrived = BotCover.arrived(mob.getLocation(), mob.getEyeLocation(), out ? life.peek : life.cover, threat, out);
        double stretch = config.timing().temperament();
        int ticks = out ? soldier.temperament.exposed(fighting ? tuning.peekTicks() : settings.peekTicks(), stretch)
                : soldier.temperament.waiting(fighting ? tuning.duckTicks() : settings.holdTicks(), stretch);
        switch (life.coverCycle.update(arrived, tick, vary(ticks))) {
            case PEEK -> {
                life.peek = findPeek(soldier, threat, fighting, ground).orElse(null);
                life.coverCycle.peek(life.peek != null);
                life.peekSuppressShots = 0;
                // Cover with no peek hid a bot for its whole turn, so one that came to fight leaves it.
                if (fighting && life.peek == null) {
                    life.blindCover = life.cover;
                    life.cover = null;
                    return Optional.empty();
                }
                life.lastPeek = life.peek == null ? life.lastPeek : life.peek;
            }
            case DUCK -> {
                if (fighting && ThreadLocalRandom.current().nextDouble() < soldier.temperament.likelier(peeking.repositionChance())) {
                    var current = life.cover;
                    findCover(soldier, threat, radius, usable.and(at -> current.distanceSquared(at) >= 2.25))
                            .ifPresent(other -> {
                                life.cover = other;
                                // The walk to other cover is no step back, so the bot fires on its way.
                                life.coverCycle.reset();
                            });
                }
            }
            case STAY -> { }
        }
        return Optional.of(life.coverCycle.peeking() ? life.peek : life.cover);
    }

    /** The nearest spot within {@code radius} blocks that hides the bot from {@code threat} and no teammate holds. */
    private Optional<Location> findCover(Soldier soldier, Location threat, double radius, Predicate<Location> usable) {
        var mob = soldier.body;
        var preferred = new ArrayList<Location>();
        if (soldier.life.objective >= 0) {
            for (var route : game.map().posts().get(soldier.life.objective).routes().get(soldier.faction)) {
                preferred.add(route.cover());
                preferred.add(route.retreat());
            }
        }
        return BotCover.find(mob, mob.getLocation(), preferred, radius, at ->
                game.map().playArea().contains(at.toVector()) && BotCover.shields(at, mob.getEyeHeight(), threat)
                        && usable.test(at)
                        && (soldier.life.unreachedCover == null || soldier.life.unreachedCover.distanceSquared(at) >= 2.25)
                        && soldiers.stream().noneMatch(other -> other != soldier && other.body != null
                        && other.life.cover != null && other.life.cover.distanceSquared(at) < 2.25));
    }

    /**
     * The spot nearest a bot's cover with a clear line to {@code threat}. A bot {@code fighting} now and then passes over
     * the spot it peeked from last, so it does not show itself in one place every time.
     */
    private Optional<Location> findPeek(Soldier soldier, Location threat, boolean fighting, Predicate<Location> ground) {
        var mob = soldier.body;
        var life = soldier.life;
        var preferred = life.objective < 0 ? List.<Location>of()
                : game.map().posts().get(life.objective).routes().get(soldier.faction).stream().map(FrontMap.Route::peek).toList();
        double reach = fighting ? config.peeking().reach() : Math.min(4, config.cover().searchRadius());
        Predicate<Location> clear = at -> game.map().playArea().contains(at.toVector()) && at.distanceSquared(life.cover) >= 1
                && ground.test(at) && BotCover.clearPeek(at, mob.getEyeHeight(), threat);
        var last = life.lastPeek;
        if (fighting && last != null && ThreadLocalRandom.current().nextDouble() < config.peeking().shiftChance()) {
            var shifted = BotCover.find(mob, life.cover, preferred, reach, clear.and(at -> last.distanceSquared(at) >= 1));
            if (shifted.isPresent()) {
                return shifted;
            }
        }
        return BotCover.find(mob, life.cover, preferred, reach, clear);
    }

    /** {@code ticks} give or take {@code timing.jitter} of them, so no wait runs like clockwork. */
    private int vary(int ticks) {
        double jitter = config.timing().jitter();
        return jitter <= 0 ? ticks : (int) Math.round(ticks * ThreadLocalRandom.current().nextDouble(1 - jitter, 1 + jitter));
    }

    private void call(Soldier soldier, String cue, long tick) {
        var voice = config.voice();
        if (!voice.enabled() || voice.volume() <= 0 || tick < voiceAt || tick < soldier.life.voiceAt || !game.radio().infantryReady(tick)) {
            return;
        }
        var at = soldier.body.getEyeLocation();
        var listeners = game.combatants().stream().filter(Player.class::isInstance).map(Player.class::cast)
                .filter(player -> player.getWorld().equals(at.getWorld()) && player.getLocation().distanceSquared(at) <= voice.range() * voice.range())
                .toList();
        if (listeners.isEmpty()) {
            return;
        }
        String sound = "blockcraft:sternenfront.bot." + soldier.faction.key() + "." + cue;
        listeners.forEach(player -> player.playSound(at, sound, SoundCategory.VOICE, voice.volume(), 1));
        game.radio().infantrySpoke(tick);
        voiceAt = tick + voice.globalCooldownTicks();
        soldier.life.voiceAt = tick + voice.soldierCooldownTicks();
    }

    private void fire(Soldier soldier, double distance, long tick) {
        var blaster = soldier.role.blaster(soldier.faction);
        if (tick < soldier.life.pauseUntil || soldier.life.volley.active() || soldier.life.sprinting
                || handling.lowered(blaster, soldier.life.sprintedAt, tick)
                || soldier.life.standShots > 0 && BotAim.moving(true, soldier.body.getVelocity())) {
            return;
        }
        var stats = game.firing(soldier.body, blaster);
        if (soldier.life.heat.warning(1, stats.heat()) && squadmateVenting(soldier, tick)) {
            return;
        }
        int pace = tuning.shotTicks() * stats.cooldownTicks() / game.config().stats(blaster).cooldownTicks();
        var fired = soldier.life.heat.fire(tick, Math.max(pace, stats.cooldownTicks()), stats.heat());
        if (fired != Heat.Trigger.FIRED && fired != Heat.Trigger.OVERHEATED) {
            return;
        }
        soldier.life.protectedUntil = 0;
        if (soldier.life.suppress != null) {
            soldier.life.peekSuppressShots++;
        }
        // A tick later, so this shot leaves before the bot turns to run on.
        if (soldier.life.standShots > 0 && --soldier.life.standShots == 0) {
            soldier.life.standUntil = tick + 1;
        }
        soldier.life.catchingVent = fired == Heat.Trigger.OVERHEATED && ThreadLocalRandom.current().nextDouble() < tuning.ventCatch();
        soldier.life.volley.start(tick, stats.bolts(), stats.burstTicks());
        if (tuning.burstShots() > 0 && ++soldier.life.burst >= config.burst().shots(tuning.burstShots(), tuning.burstFarShare(), distance)) {
            soldier.life.burst = 0;
            soldier.life.pauseUntil = tick + vary(soldier.temperament.waiting(tuning.burstPauseTicks(), config.timing().temperament()));
        }
    }

    /** A bot holds the shot that would overheat its gun while a teammate vents, so a team never vents all at once. */
    private boolean squadmateVenting(Soldier soldier, long tick) {
        return soldier.team != null && members(soldier.team).stream()
                .anyMatch(other -> other != soldier && deployed(other) && other.life.heat.venting(tick));
    }

    /** Pulls the trigger as the cooling heat enters the vent's window, as a practised player does, which ends the vent. */
    private static void catchVent(Life life, long tick) {
        var window = life.heat.window(tick);
        int lit = life.heat.litCells(tick);
        if (window.isEmpty()) {
            life.catchingVent = false;
        } else if (lit > window.get().low() && lit <= window.get().high()) {
            life.heat.pull(tick);
            life.catchingVent = false;
        }
    }

    /**
     * A bot can only fire where its arms reach, so a target behind it means stopping and turning round first; one that
     * is running for cover, its medic or its next bound keeps running instead, and one fighting from cover finishes its
     * short step back from its peek.
     */
    private static void turnToFire(Soldier soldier, long tick) {
        if (keepsRunning(soldier, tick) || soldier.life.fighting && soldier.life.coverCycle.ducking()) {
            return;
        }
        var body = soldier.body;
        body.getPathfinder().stopPathfinding();
        float yaw = BotAim.turnYaw(body.getBodyYaw(), soldier.life.aim, TURN_TO_FIRE_DEGREES);
        body.setBodyYaw(yaw);
        body.setRotation(yaw, body.getPitch());
    }

    private void fireVolley(Soldier soldier, long tick) {
        if (!soldier.life.volley.active()) {
            return;
        }
        var target = soldier.life.target == null ? null : Bukkit.getEntity(soldier.life.target);
        boolean sighted = target instanceof LivingEntity enemy && game.hittable(soldier.faction, enemy)
                && sees(soldier.body, enemy);
        if (!sighted && soldier.life.suppress == null) {
            soldier.life.volley.clear();
            return;
        }
        if (!BotAim.covers(soldier.body.getBodyYaw(), soldier.life.aim, FIRE_ARC_DEGREES)) {
            turnToFire(soldier, tick);
            return;
        }
        if (!BotAim.covers(soldier.body.getYaw(), soldier.life.aim, GUN_ON_AIM_DEGREES)) {
            return;
        }
        while (soldier.life.volley.next(tick)) {
            var blaster = soldier.role.blaster(soldier.faction);
            var aim = soldier.life.aim.clone();
            var random = ThreadLocalRandom.current();
            double profileSpread = blaster.isLongRifle() ? tuning.spread() * config.marksman().aimShare() : tuning.spread();
            double settled = Math.max(profileSpread, game.config().stats(blaster).spread());
            double spread = handling.spread(blaster, settled, WeaponHandling.Posture.walking(BotAim.moving(false, soldier.body.getVelocity())),
                    soldier.life.heat.level())
                    * (sighted ? BotAim.settle(tick - soldier.life.acquiredAt, tuning.settleTicks(), tuning.settleSpread()) : SUPPRESSING_SPREAD)
                    * soldier.life.suppression.spread(tick, config.shaken());
            if (sighted) {
                aim.add(BotAim.misaim(soldier.life.aim, soldier.misaimAngle, settled * tuning.settleSpread(),
                        tick - soldier.life.acquiredAt, tuning.settleTicks()));
            }
            if (spread > 0) {
                aim.add(new Vector(random.nextDouble(-spread, spread), random.nextDouble(-spread, spread),
                        random.nextDouble(-spread, spread)));
            }
            aim.normalize();
            game.fireBot(soldier.body, soldier.faction, blaster, aim, tuning.damageScale(), tuning.headshots());
            boolean atPlayer = sighted && target instanceof Player;
            game.analytics().botShot(soldier.role, atPlayer);
            if (atPlayer && soldier.life.firstSightAt >= 0) {
                game.analytics().botReacted(soldier.role, (int) (tick - soldier.life.firstSightAt));
                soldier.life.firstSightAt = -1;
            }
            soldier.body.swingMainHand();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        var soldier = bodies.get(event.getEntity().getUniqueId());
        if (soldier != null && event.getFinalDamage() > 0) {
            soldier.life.hurtAt = game.tick();
            sayHurt(soldier, soldier.life.hurtAt);
        }
        if (soldier != null && event.getFinalDamage() > 0
                && event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker
                && game.hittable(soldier.faction, attacker)) {
            soldier.life.attacker = attacker.getUniqueId();
            soldier.life.attackedUntil = game.tick() + config.memoryTicks();
            soldier.life.underFireUntil = game.tick() + UNDER_FIRE_TICKS;
            soldier.life.heard = attacker.getLocation();
            soldier.life.heardUntil = game.tick() + config.alarmTicks();
        }
    }

    private void sayHurt(Soldier soldier, long tick) {
        if (tick < soldier.hurtSoundUntil) {
            return;
        }
        soldier.hurtSoundUntil = tick + config.hurtSound().cooldownTicks();
        // At its position, not on the bot itself: clients drop sounds bound to a silent entity, and bots are silent.
        soldier.body.getWorld().playSound(soldier.body.getLocation(), "blockcraft:sternenfront.hurt." + soldier.faction.key(), SoundCategory.PLAYERS,
                config.hurtSound().volume(), (float) ThreadLocalRandom.current().nextDouble(0.94, 1.06));
    }

    /** Only a change of target calls this, so a reaction under way for one target never starts over. */
    private void pick(Soldier soldier, UUID target, long tick, int reaction) {
        soldier.life.volley.clear();
        soldier.life.target = target;
        soldier.life.reactAt = tick + reaction + ThreadLocalRandom.current().nextInt(reaction + 1);
        soldier.life.acquiredAt = tick;
        soldier.life.tracked = null;
        soldier.life.targetStillness.clear();
        soldier.life.targetStill = 0;
        soldier.life.flicking = true;
        soldier.life.flick = null;
        soldier.misaimAngle = ThreadLocalRandom.current().nextDouble(2 * Math.PI);
    }

    private Optional<LivingEntity> patient(Soldier soldier, long tick, boolean checkPath) {
        var here = soldier.body.getLocation();
        var candidates = game.combatants().stream().filter(ally -> !ally.equals(soldier.body)
                        && game.factionOf(ally).filter(soldier.faction::equals).isPresent())
                .filter(ally -> here.getWorld().equals(ally.getWorld()))
                .filter(ally -> ally.getHealth() < ally.getAttribute(Attribute.MAX_HEALTH).getValue())
                .filter(ally -> here.distanceSquared(ally.getLocation()) <= 18 * 18).toList();
        var patients = candidates.stream().map(ally -> new BotPatients.Patient(ally.getUniqueId(),
                ally.getHealth() / ally.getAttribute(Attribute.MAX_HEALTH).getValue(),
                here.distanceSquared(ally.getLocation()) <= 16 && soldier.body.hasLineOfSight(ally))).toList();
        var selected = soldier.life.patients.choose(patients, tick, config.medic(), id -> {
            if (!checkPath) {
                return true;
            }
            var ally = candidates.stream().filter(candidate -> candidate.getUniqueId().equals(id)).findFirst().orElseThrow();
            soldier.body.getPathfinder().stopPathfinding();
            var path = soldier.body.getPathfinder().findPath(ally.getLocation());
            return path != null && path.canReachFinalPoint();
        });
        return candidates.stream().filter(ally -> selected.filter(ally.getUniqueId()::equals).isPresent()).findFirst();
    }

    private void support(Soldier soldier, long tick) {
        if (tick < soldier.life.healAt) {
            return;
        }
        patient(soldier, tick, false).filter(ally -> ally.getLocation().distanceSquared(soldier.body.getLocation()) <= 16)
                .filter(soldier.body::hasLineOfSight).ifPresent(ally -> {
                    game.heal(ally, config.healAmount());
                    ally.getWorld().spawnParticle(Particle.HEART, ally.getLocation().add(0, 1.8, 0), 2, 0.2, 0.1, 0.2, 0);
                    soldier.life.healAt = tick + config.healTicks();
                    call(soldier, "heal", tick);
                });
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        var soldier = bodies.get(event.getEntity().getUniqueId());
        if (soldier == null) {
            return;
        }
        if (protectedFromDamage(soldier.body)) {
            event.setCancelled(true);
            return;
        }
        if (event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker
                && game.factionOf(attacker).filter(faction -> faction != soldier.faction).isEmpty()) {
            event.setCancelled(true);
        }
        if (event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Player player && Melee.swing(hit)) {
            var held = player.getInventory().getItemInMainHand();
            if (!game.onField(player) || player.isInsideVehicle() || Sabers.isSaber(held) && !Sabers.isLit(held)) {
                event.setCancelled(true);
            }
            if (game.heroOf(player).filter(Hero::bladed).isPresent()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onMelee(EntityDamageByEntityEvent event) {
        var soldier = bodies.get(event.getEntity().getUniqueId());
        if (soldier != null && event.getDamager() instanceof Player player && Melee.swing(event) && game.onField(player)) {
            game.endProtection(player);
            game.landed(player, soldier.body);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        var soldier = bodies.remove(event.getEntity().getUniqueId());
        if (soldier == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        soldier.body = null;
        soldier.life.recovery.clear();
        soldier.life.patients.clear();
        soldier.deployAt = game.tick() + game.config().respawn().seconds() * 20L;
        var killer = event.getDamageSource().getCausingEntity() instanceof Player player
                ? Optional.of(player) : Optional.<Player>empty();
        game.botDied(event.getEntity(), soldier.faction, new Squadmate(soldier.number, soldier.role, Optional.empty()), killer,
                config.killPoints());
        if (soldier.team != null && soldier.guarding < 0 && event.getDamageSource().getCausingEntity() instanceof LivingEntity enemy
                && game.hittable(soldier.faction, enemy)) {
            alarm(soldier.team, event.getEntity().getLocation(), enemy.getLocation());
        }
    }

    /** Teammates close enough to have seen it turn on where the killer stood, and the nearest of them calls it. */
    private void alarm(Fireteam team, Location fallen, Location killer) {
        long tick = game.tick();
        double reach = config.squad().catchUpDistance();
        members(team).stream().filter(Bots::deployed).filter(other -> other.guarding < 0)
                .filter(other -> other.body.getWorld().equals(fallen.getWorld()) && other.body.getLocation().distanceSquared(fallen) <= reach * reach)
                .min(Comparator.comparingDouble(other -> other.body.getLocation().distanceSquared(fallen)))
                .ifPresent(nearest -> {
                    team.alarm = killer.clone();
                    team.alarmUntil = tick + config.alarmTicks();
                    call(nearest, "contact", tick);
                });
    }

    @EventHandler
    public void onShot(ShotEvent event) {
        var shooter = event.shooter();
        var faction = game.factionOf(shooter);
        if (faction.isEmpty()) {
            return;
        }
        var at = shooter.getLocation();
        double range = config.hearingRange();
        long tick = game.tick();
        soldiers.stream().filter(Bots::deployed).filter(soldier -> soldier.faction != faction.get())
                .filter(soldier -> soldier.body.getWorld().equals(at.getWorld()) && squaredDistance(soldier.body, at) <= range * range)
                .forEach(soldier -> {
                    soldier.life.heard = at;
                    soldier.life.heardUntil = tick + config.alarmTicks();
                });
    }

    private static double squaredDistance(Entity entity, Location at) {
        double x = entity.getX() - at.getX();
        double y = entity.getY() - at.getY();
        double z = entity.getZ() - at.getZ();
        return x * x + y * y + z * z;
    }

    private void remove(Soldier soldier) {
        if (soldier.body != null) {
            game.support().removed(soldier.body);
            bodies.remove(soldier.body.getUniqueId());
            identitiesUntil.put(soldier.body.getUniqueId(), game.tick() + IDENTITY_AFTER_DEATH_TICKS);
            soldier.nameplate.remove();
            soldier.body.remove();
            soldier.body = null;
        }
    }

    /** Every fireteam weighs its objective afresh, even one still on its way to a post it wanted before. */
    public void reconsider() {
        teams.forEach(team -> team.objective = -1);
    }

    public void sightShare(double share) {
        sightShare = share;
    }

    public void clear() {
        for (var player : Bukkit.getOnlinePlayers()) {
            for (var faction : Faction.values()) {
                for (var cue : List.of("contact", "cover", "advance", "heal")) {
                    player.stopSound("blockcraft:sternenfront.bot." + faction.key() + "." + cue, SoundCategory.VOICE);
                }
            }
        }
        voiceAt = 0;
        sightShare = 1;
        soldiers.forEach(this::remove);
        soldiers.clear();
        teams.clear();
        squads.clear();
        idlePlayers.clear();
        bodies.clear();
        identities.clear();
        identitiesUntil.clear();
    }
}
