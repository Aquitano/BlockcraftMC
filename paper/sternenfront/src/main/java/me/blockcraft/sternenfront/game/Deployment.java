package me.blockcraft.sternenfront.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.sternenfront.config.FeelConfig;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;
import me.blockcraft.sternenfront.reinforcement.ReinforcementRoster;
import me.blockcraft.sternenfront.menu.DeployMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * The way onto the field: the deploy menu above the map, at once for the first deployment and after the kill cam and a
 * wait for every later one, and the deployment.
 */
public final class Deployment {

    private static final long TICKS_PER_SECOND = 20;
    private static final int DEPLOY_SLOT = 4;
    private static final double KILL_CAM_BACK = 2.5;
    private static final double KILL_CAM_UP = 1;
    private static final double KILL_CAM_CLEARANCE = 0.4;
    /**
     * The keys a role's first and second ability sit on, as the HUD and the deploy screen draw them. Their widths are
     * counted, so they cannot name the player's own binding the way chat does with {@link #CONTROL_BINDINGS}.
     */
    public static final List<String> CONTROL_KEYS = List.of("F", "Q");
    /** The client's bindings for those keys, which it names in the player's own language and layout. */
    private static final List<String> CONTROL_BINDINGS = List.of("key.swapOffhand", "key.drop");

    private final SternenfrontGame game;
    private final SpawnSpots spawnSpots;
    private final FeelConfig feel;
    private final BattlePresentation presentation;
    private final Runnable sidebarChanged;
    private final Map<UUID, DeployMenu> deployMenus = new HashMap<>();
    /** Whose kill a dead player watches before they choose where to deploy. */
    private final Map<UUID, UUID> killers = new HashMap<>();
    /** Kill cams from the respawn until the deploy screen opens, which holds off the automatic deployment till then. */
    private final Map<UUID, BukkitRunnable> killCams = new HashMap<>();
    /** The abilities each player was last told about, so the chat explains them again only when they change. */
    private final Map<UUID, List<String>> controls = new HashMap<>();
    private final Map<UUID, Spawn> remembered = new HashMap<>();
    /** Who has boarded for a deployment this round, whose next landing is no longer their first. */
    private final Set<UUID> boarded = new HashSet<>();
    /** Why the player's last click on a spawn was refused, until their next choice. */
    private final Map<UUID, Component> refusals = new HashMap<>();
    /** Who has been on the field this round, so the round's opening reaches each player once, as they first land. */
    private final Set<UUID> landed = new HashSet<>();

    /** Why a spawn is closed to a side: a post it does not hold or where enemies are near, or the dropship outside its assault. */
    public enum Lock {
        ENEMY_POST, NEUTRAL_POST, THREATENED_POST, NO_ASSAULT;

        String messageKey() {
            return "deploy.refused." + name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    Deployment(SternenfrontGame game, SpawnSpots spawnSpots, FeelConfig feel, BattlePresentation presentation, Runnable sidebarChanged) {
        this.game = game;
        this.spawnSpots = spawnSpots;
        this.feel = feel;
        this.presentation = presentation;
        this.sidebarChanged = sidebarChanged;
    }

    void killedBy(Player victim, LivingEntity killer) {
        killers.put(victim.getUniqueId(), killer.getUniqueId());
    }

    /**
     * Off the field from the respawn on, so that nothing fights or draws them in the tick before their kill cam or deploy
     * screen begins.
     */
    void respawned(Player player) {
        game.fighter(player).choosing(Optional.of(newChoosing()));
        var killer = Optional.ofNullable(killers.remove(player.getUniqueId())).map(Bukkit::getEntity)
                .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast)
                .filter(game::onField).filter(ignored -> feel.killCamTicks() > 0);
        Tasks.sync(game.plugin(), () -> killer.ifPresentOrElse(by -> watchKiller(player, by), () -> openScreen(player)));
    }

    /**
     * The kill cam, the same for a player's kill as for a bot's: the screen stays black until the camera is on the
     * killer, fades in on the round through their eyes and cuts to the deploy screen after
     * {@code killcam.ticks} from the respawn. The wait for the next deploy runs meanwhile. A client ignores a camera
     * on an entity it has not been sent, which after the respawn waits on the killer's chunk, so the camera waits for
     * that, and gives up for the deploy screen after half the kill cam. Meanwhile the player flies just behind and above
     * the killer, looking at them, which is what a client shows where the black does not reach it, as under a shader
     * pack: a spectator who cannot fly sinks below the death height, and the overview teleport that answers it,
     * acknowledged while the server holds them at the killer, fails the movement check every round trip.
     */
    private void watchKiller(Player player, LivingEntity killer) {
        if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.isPlaying(player) || !game.choosing(player)) {
            return;
        }
        PlayerReset.reset(player, GameMode.SPECTATOR);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.teleport(behind(player, killer));
        presentation.black(player);
        BlockcraftApi.get().notifications().status(player, game.messages().get("killcam.watching", Placeholder.component("killer", game.nameOf(killer))));
        int ticks = feel.killCamTicks();
        var camera = new BukkitRunnable() {
            private int age;
            private boolean watching;

            @Override
            public void run() {
                if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.choosing(player) || player.getGameMode() != GameMode.SPECTATOR) {
                    cancel();
                    if (killCams.remove(player.getUniqueId(), this)) presentation.clearCut(player);
                    return;
                }
                age++;
                boolean there = game.onField(killer) && killer.getWorld().equals(player.getWorld());
                if (!watching && there && killer.isTrackedBy(player)) {
                    watching = true;
                    player.setSpectatorTarget(killer);
                    presentation.fadeIn(player, () -> { });
                } else if (!watching && (!there || age >= ticks / 2)) {
                    cancel();
                    presentation.fadeIn(player, () -> leaveKillCam(player));
                } else if (watching && (!there || age >= ticks || !killer.equals(player.getSpectatorTarget()))) {
                    cancel();
                    presentation.cut(player, () -> leaveKillCam(player));
                }
            }
        };
        Optional.ofNullable(killCams.put(player.getUniqueId(), camera)).ifPresent(BukkitRunnable::cancel);
        camera.runTaskTimer(game.plugin(), 1, 1);
    }

    /** Where {@code player}'s eyes look at the killer from behind and above, short of any wall in between. */
    private static Location behind(Player player, LivingEntity killer) {
        var eye = killer.getEyeLocation();
        var back = eye.getDirection().setY(0);
        back = back.lengthSquared() < 1.0E-4 ? new Vector(0, 0, 1) : back.normalize().multiply(-1);
        var offset = back.multiply(KILL_CAM_BACK).setY(KILL_CAM_UP);
        double length = offset.length();
        var wall = FurnitureSolids.rayTrace(eye, offset.clone().multiply(1 / length), length);
        double share = wall == null ? 1 : Math.max(0, wall.getHitPosition().distance(eye.toVector()) - KILL_CAM_CLEARANCE) / length;
        var camera = eye.clone().add(offset.multiply(share));
        camera.setDirection(eye.toVector().subtract(camera.toVector()));
        return camera.subtract(0, player.getEyeHeight(), 0);
    }

    private void leaveKillCam(Player player) {
        if (player.isOnline() && player.getGameMode() == GameMode.SPECTATOR) {
            player.setSpectatorTarget(null);
        }
        beginChoosing(player);
    }

    /** The deploy screen, faded in from black: after the intro's black frame, a death without a kill cam or a rejoin. */
    private void openScreen(Player player) {
        presentation.fadeIn(player, () -> beginChoosing(player));
    }

    private Fighter.Choosing newChoosing() {
        var respawn = game.config().respawn();
        return Fighter.Choosing.begin(game.tick() + respawn.seconds() * TICKS_PER_SECOND,
                game.tick() + respawn.autoSeconds() * TICKS_PER_SECOND);
    }

    /**
     * The first deployment of a round or of a late joiner: the deploy screen's unit view, with no wait and with time to
     * read it, since this is where a player chooses whom to fight as.
     */
    void beginFirst(Player player) {
        game.fighter(player).choosing(Optional.of(Fighter.Choosing.begin(game.tick(),
                game.tick() + game.config().respawn().firstSeconds() * TICKS_PER_SECOND).show(Fighter.Choosing.Step.UNIT)));
        openScreen(player);
    }

    /** A change of whom the player deploys as, which leaves them the planning time to pick a spawn as well. */
    void planning(Player player) {
        var respawn = game.config().respawn();
        game.fighterIfAny(player).ifPresent(fighter -> fighter.choosing().ifPresent(choosing -> fighter.choosing(Optional.of(
                choosing.extend(choosing.readyTick() + (respawn.planningSeconds() - respawn.seconds()) * TICKS_PER_SECOND)))));
        refreshMenu(player);
    }

    /** The deploy screen's other view. Turning to the units is the start of a change of unit, so it gets the planning time. */
    public void show(Player player, Fighter.Choosing.Step step) {
        var fighter = game.fighterIfAny(player);
        if (fighter.isEmpty() || fighter.get().choosing().isEmpty() || !deciding(player)) {
            return;
        }
        fighter.get().choosing(fighter.get().choosing().map(choosing -> choosing.show(step)));
        if (step == Fighter.Choosing.Step.UNIT) {
            planning(player);
        } else {
            refreshMenu(player);
        }
    }

    void rejoined(Player player) {
        game.fighter(player).choosing(Optional.of(newChoosing()));
        openScreen(player);
    }

    /** Dead and watching from above, unseen and unhurt, with the deploy menu open. */
    void beginChoosing(Player player) {
        if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.isPlaying(player)) {
            return;
        }
        var fighter = game.fighter(player);
        Optional.ofNullable(killCams.remove(player.getUniqueId())).ifPresent(BukkitRunnable::cancel);
        game.lowerAim(player);
        PlayerReset.reset(player, GameMode.ADVENTURE);
        player.teleport(game.map().overview());
        player.setGlowing(false);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setCollidable(false);
        player.setInvulnerable(true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        Bukkit.getOnlinePlayers().stream().filter(other -> !other.equals(player)).forEach(other -> other.hidePlayer(game.plugin(), player));
        fighter.choosing(Optional.of(fighter.choosing().orElseGet(this::newChoosing)));
        refusals.remove(player.getUniqueId());
        player.getInventory().setItem(DEPLOY_SLOT, game.loadouts().deployItem());
        player.getInventory().setHeldItemSlot(DEPLOY_SLOT);
        openDeploy(player);
        showChoosing(player);
    }

    public void openDeploy(Player player) {
        if (!deciding(player)) {
            return;
        }
        var menu = new DeployMenu(game, player);
        deployMenus.put(player.getUniqueId(), menu);
        menu.open(player);
    }

    /** A spawn chosen in the deploy menu: taken at once when the wait is over, else as soon as it is. */
    public void choose(Player player, Spawn spawn) {
        choose(player, spawn, true);
    }

    private void choose(Player player, Spawn spawn, boolean remember) {
        var fighter = game.fighterIfAny(player);
        var faction = game.factionOf(player);
        if (fighter.isEmpty() || fighter.get().choosing().isEmpty() || faction.isEmpty() || !deciding(player)) {
            return;
        }
        var lock = lock(faction.get(), spawn);
        if (lock.isPresent()) {
            refusals.put(player.getUniqueId(), refusal(lock.get(), spawn));
            Sounds.MENU_DENY.play(player);
            refreshMenu(player);
            return;
        }
        if (remember) remembered.put(player.getUniqueId(), spawn);
        var choosing = fighter.get().choosing().get().choose(spawn);
        fighter.get().choosing(Optional.of(choosing));
        if (game.tick() >= choosing.readyTick()) {
            deploy(player, spawn);
        } else {
            showChoosing(player);
        }
    }

    /**
     * Whether the player may still change whom they deploy as and where: not once the fade to their deployment began,
     * which lands them where and as whom they were when it began.
     */
    public boolean deciding(Player player) {
        return game.choosing(player) && !presentation.deploying(player);
    }

    public boolean available(Faction faction, Spawn spawn) {
        return lock(faction, spawn).isEmpty();
    }

    public Optional<Lock> lock(Faction faction, Spawn spawn) {
        return switch (spawn) {
            case Spawn.Headquarters ignored -> Optional.empty();
            case Spawn.Post post when post.index() < 0 || post.index() >= game.posts().size() -> Optional.of(Lock.NEUTRAL_POST);
            case Spawn.Post post -> {
                var owner = game.posts().owner(post.index());
                yield owner.isEmpty() ? Optional.of(Lock.NEUTRAL_POST) : owner.get() != faction ? Optional.of(Lock.ENEMY_POST)
                        : safePost(faction, post.index()) ? Optional.empty() : Optional.of(Lock.THREATENED_POST);
            }
            case Spawn.Dropship ignored -> game.front().filter(assault -> assault.trailing() == faction).isPresent()
                    ? Optional.empty() : Optional.of(Lock.NO_ASSAULT);
        };
    }

    private Component refusal(Lock lock, Spawn spawn) {
        return spawn instanceof Spawn.Post post && post.index() >= 0 && post.index() < game.posts().size()
                ? game.messages().get(lock.messageKey(), game.posts().name(post.index()))
                : game.messages().get(lock.messageKey());
    }

    /** Why the player's last click on a spawn was refused, which the deploy screen shows until their next click. */
    public Optional<Component> refusal(Player player) {
        return Optional.ofNullable(refusals.get(player.getUniqueId()));
    }

    public void clearRefusal(Player player) {
        refusals.remove(player.getUniqueId());
    }

    private boolean safePost(Faction faction, int index) {
        var site = game.map().posts().get(index);
        var enemies = game.combatants().stream().filter(other -> game.factionOf(other).filter(faction.enemy()::equals).isPresent())
                .map(org.bukkit.entity.LivingEntity::getLocation).toList();
        double clearance = game.config().respawn().enemyClearance();
        return enemies.stream().noneMatch(site::contains) && SpawnSpots.hasClearSpawn(site.spawns(), enemies, clearance);
    }

    /** Seconds until the player may deploy, 0 once they may. */
    public long waitSeconds(Player player) {
        return game.fighterIfAny(player).flatMap(Fighter::choosing).map(choosing -> seconds(choosing.readyTick() - game.tick())).orElse(0L);
    }

    /** Seconds until the player deploys without confirming. */
    public long autoSeconds(Player player) {
        return game.fighterIfAny(player).flatMap(Fighter::choosing).map(choosing -> seconds(choosing.autoTick() - game.tick())).orElse(0L);
    }

    /** When the player deploys: after the wait once confirmed, else when they may or when the timer deploys them. */
    public Component status(Player player) {
        var messages = game.messages();
        var choosing = game.fighterIfAny(player).flatMap(Fighter::choosing);
        long wait = waitSeconds(player);
        return choosing.filter(Fighter.Choosing::confirmed).isPresent()
                ? messages.get("deploy.status-queued", Formatter.number("seconds", wait)) : wait > 0
                ? messages.get("deploy.status-waiting", Formatter.number("seconds", wait))
                : messages.get("deploy.status-ready", Formatter.number("seconds", autoSeconds(player)));
    }

    public BattlePlan.Recommendation recommendation(Player player) {
        var faction = game.factionOf(player).orElseThrow();
        return BattlePlan.recommend(plannedPosts(faction), headquarters(faction), headquarters(faction.enemy()),
                Optional.ofNullable(remembered.get(player.getUniqueId())), spawn -> available(faction, spawn));
    }

    public Spawn recommended(Player player) {
        return recommendation(player).spawn();
    }

    public Spawn suggested(Player player) {
        var faction = game.factionOf(player).orElseThrow();
        return game.fighter(player).choosing().flatMap(Fighter.Choosing::chosen)
                .filter(spawn -> available(faction, spawn)).orElseGet(() -> recommended(player));
    }

    public void quickDeploy(Player player) {
        if (game.choosing(player)) choose(player, suggested(player), false);
    }

    /** The post the minimap marks for the player: the assault's priority, the nearest one to take, or the one to hold. */
    public OptionalInt postToHeadFor(Player player) {
        return game.factionOf(player).flatMap(faction -> BattlePlan.postToHeadFor(plannedPosts(faction), point(player.getLocation()),
                headquarters(faction.enemy()))).map(target -> OptionalInt.of(target.index())).orElseGet(OptionalInt::empty);
    }

    private List<BattlePlan.Post> plannedPosts(Faction faction) {
        var respawn = game.config().respawn();
        var field = game.combatants().stream().flatMap(entity -> game.factionOf(entity)
                .map(side -> Map.entry(side, entity.getLocation())).stream()).toList();
        return game.posts().indices().stream().map(index -> {
            var center = game.map().posts().get(index).center();
            var near = field.stream().filter(entry -> entry.getValue().getWorld().equals(center.getWorld())
                    && entry.getValue().distanceSquared(center) <= respawn.fightRadius() * respawn.fightRadius()).toList();
            long attackers = near.stream().filter(entry -> entry.getKey() == faction.enemy()).count();
            long defenders = near.stream().filter(entry -> entry.getKey() == faction).count();
            boolean taken = game.posts().owner(index).filter(faction::equals).isPresent() && game.posts().capturedAt(index).stream()
                    .anyMatch(at -> game.tick() - at < respawn.takenSeconds() * TICKS_PER_SECOND);
            return new BattlePlan.Post(index, point(center), available(faction, new Spawn.Post(index)), game.posts().priority(index),
                    attackers > 0 && defenders <= attackers, taken);
        }).toList();
    }

    private BattlePlan.Point headquarters(Faction faction) {
        var center = game.map().headquarters().get(faction).zone().getCenter();
        return new BattlePlan.Point(center.getX(), center.getZ());
    }

    private static BattlePlan.Point point(Location location) {
        return new BattlePlan.Point(location.getX(), location.getZ());
    }

    void deployWhenDue(Player player, Fighter fighter) {
        if (killCams.containsKey(player.getUniqueId())) return;
        fighter.choosing().ifPresent(choosing -> {
            if (choosing.manualReady(game.tick())) {
                deploy(player, choosing.chosen().orElseThrow());
            } else if (game.tick() >= choosing.autoTick()) {
                deploy(player, suggested(player));
            }
        });
    }

    void showChoosing(Player player) {
        var fighter = game.fighterIfAny(player);
        if (fighter.isEmpty() || fighter.get().choosing().isEmpty() || player.getGameMode() == GameMode.SPECTATOR
                || presentation.deploying(player)) {
            return;
        }
        BlockcraftApi.get().notifications().status(player, status(player));
        refreshMenu(player);
    }

    void refreshMenu(Player player) {
        Optional.ofNullable(deployMenus.get(player.getUniqueId())).ifPresent(DeployMenu::refresh);
    }

    private static long seconds(long ticks) {
        return Math.max(0, (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
    }

    void deploy(Player player, Spawn wanted) {
        if (!deployable(player)) return;
        if (deployMenus.remove(player.getUniqueId()) != null) Menu.close(player);
        presentation.deploy(player, () -> board(player, wanted));
    }

    /** Where a lander set the player down, which stands in for a spot of the spawn it came down at. */
    private record Landed(Spawn spawn, Location spot) { }

    /**
     * Into a lander bound for the spawn the player would get now, which sets them down there, or onto that spawn at once
     * where none can come down. Their deployment checks the spawn again when the lander sets them down.
     */
    private void board(Player player, Spawn wanted) {
        var faction = game.factionOf(player);
        if (!deployable(player) || faction.isEmpty()) {
            return;
        }
        var spawn = BattlePlan.resolve(wanted, candidate -> available(faction.get(), candidate), recommended(player));
        if (!presentation.land(player, faction.get(), spawn, spot(faction.get(), spawn), boarded.add(player.getUniqueId()),
                spot -> deployNow(player, wanted, Optional.of(new Landed(spawn, spot))))) {
            deployNow(player, wanted, Optional.empty());
        }
    }

    private boolean deployable(Player player) {
        return !game.intro().running() && player.isOnline() && !player.isDead() && game.phase() == GamePhase.INGAME && game.isPlaying(player);
    }

    public Location spot(Faction faction, Spawn spawn) {
        return switch (spawn) {
            case Spawn.Headquarters ignored -> spawnSpots.safest(game.map().headquarters().get(faction).spawns(), faction);
            case Spawn.Post post -> spawnSpots.safest(game.map().posts().get(post.index()).spawns(), faction);
            case Spawn.Dropship ignored -> spawnSpots.leastCrowded(spawnSpots.dropshipSpots(game.front().orElseThrow()));
        };
    }

    private void deployNow(Player player, Spawn wanted, Optional<Landed> landed) {
        var faction = game.factionOf(player);
        if (faction.isEmpty() || !deployable(player)) {
            return;
        }
        var messages = game.messages();
        game.combat().forget(player);
        player.leaveVehicle();
        var spawn = BattlePlan.resolve(wanted, candidate -> available(faction.get(), candidate), recommended(player));
        if (!spawn.equals(wanted)) {
            player.sendMessage(messages.get("deploy.lost"));
        }
        var spot = landed.filter(at -> at.spawn().equals(spawn)).map(Landed::spot).orElseGet(() -> spot(faction.get(), spawn));
        if (landed.isEmpty() && !(spawn instanceof Spawn.Dropship)) {
            presentation.arrive(faction.get(), spot);
        }
        var picked = game.fighter(player).choosing().flatMap(Fighter.Choosing::confirmedReinforcement);
        if (picked.isPresent()) {
            var unit = picked.get();
            var result = game.reinforcementUnits().roster().deploy(player.getUniqueId(), faction.get(), unit,
                    () -> enter(player, faction.get(), spot, spawn, picked));
            if (result == ReinforcementRoster.Deployment.DEPLOYED) {
                player.sendMessage(messages.get("reinforcement.entered", Placeholder.component("unit", game.reinforcementUnits().name(unit))));
                return;
            }
            if (result == ReinforcementRoster.Deployment.FAILED) {
                deploymentFailed(player);
                return;
            }
            player.sendMessage(messages.get("reinforcement.missed", Placeholder.component("unit", game.reinforcementUnits().name(unit))));
        }
        if (!enter(player, faction.get(), spot, spawn, Optional.empty())) {
            deploymentFailed(player);
        }
    }

    private void deploymentFailed(Player player) {
        if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.isPlaying(player)) return;
        var fighter = game.fighter(player);
        fighter.choosing(Optional.of(fighter.choosing().orElseGet(this::newChoosing)
                .retry(game.tick() + game.config().respawn().autoSeconds() * TICKS_PER_SECOND)));
        player.sendMessage(game.messages().get("reinforcement.deployment-failed"));
        beginChoosing(player);
    }

    private boolean enter(Player player, Faction faction, Location spot, Spawn spawn, Optional<Reinforcement> unit) {
        if (!player.teleport(spot) || game.phase() != GamePhase.INGAME || !game.isPlaying(player) || !player.isOnline()) {
            return false;
        }
        var messages = game.messages();
        var config = game.config();
        var heroes = game.heroes();
        var fighter = game.fighter(player);
        var picked = fighter.choosing().flatMap(Fighter.Choosing::confirmedHero);
        var hero = picked.filter(chosen -> heroes.enlist(player, faction, chosen));
        if (picked.isPresent() && hero.isEmpty()) {
            player.sendMessage(messages.get("hero.missed", Placeholder.component("hero", heroes.name(picked.get()))));
        }
        if (deployMenus.remove(player.getUniqueId()) != null) {
            Menu.close(player);
        }
        reveal(player);
        PlayerReset.reset(player, GameMode.ADVENTURE);
        config.combat().apply(player);
        fighter.deployed(config.heat(), game.tick() + config.respawn().protectionSeconds() * TICKS_PER_SECOND, hero);
        fighter.reinforcement(unit);
        fighter.hurt(game.tick());
        hero.ifPresentOrElse(chosen -> {
            heroes.equip(player, faction, chosen, game.tick());
            Bukkit.broadcast(messages.get("hero.entered", game.factionName(faction), Placeholder.component("hero", heroes.name(chosen)),
                    Placeholder.unparsed("player", player.getName())));
            Bukkit.getOnlinePlayers().forEach(Sounds.NOTIFY::play);
        }, () -> unit.ifPresentOrElse(chosen -> game.reinforcementUnits().equip(player, chosen),
                () -> {
                    game.loadouts().equip(player, faction, fighter.combatClass(), fighter.classBlaster(faction, fighter.combatClass()));
                    game.rememberClass(player, fighter.combatClass());
                }));
        player.getInventory().setHeldItemSlot(0);
        player.setFoodLevel(20);
        player.setSaturation(20);
        Sounds.TELEPORT.play(player);
        if (landed.add(player.getUniqueId())) {
            game.firstLanding(player);
        }
        controlsChanged(player);
        presentation.deployed(player, spawn);
        sidebarChanged.run();
        return true;
    }

    void controlsChanged(Player player) {
        if (!game.onField(player)) return;
        var fighter = game.fighter(player);
        var faction = game.factionOf(player);
        if (faction.isEmpty()) return;
        var keys = fighter.hero().map(chosen -> chosen.abilities().stream().map(ability -> "hero.ability." + ability.key()).toList())
                .orElseGet(() -> fighter.abilities(faction.get()).stream().map(ability -> ability.messageKey(faction.get())).toList());
        var weapon = fighter.hero().filter(chosen -> chosen.weapon() instanceof Hero.Weapon.Saber).map(chosen -> "deploy.saber-controls")
                .or(() -> fighter.blaster(faction.get()).map(blaster -> blaster.isLongRifle() ? "deploy.scope-controls"
                        : game.config().stats(blaster).mode() == Blaster.FireMode.AUTOMATIC ? "deploy.automatic-controls" : "deploy.blaster-controls"));
        var told = new ArrayList<>(keys);
        weapon.ifPresent(told::add);
        var previous = controls.put(player.getUniqueId(), told);
        if (told.equals(previous)) return;
        var messages = game.messages();
        weapon.ifPresent(line -> player.sendMessage(messages.get(line)));
        for (int index = 0; index < Math.min(keys.size(), CONTROL_KEYS.size()); index++) {
            var key = keys.get(index);
            player.sendMessage(messages.get("deploy.controls", Placeholder.component("key", Component.keybind(CONTROL_BINDINGS.get(index))),
                    Placeholder.component("name", messages.get(key + ".name")),
                    Placeholder.component("ability", messages.get("combat.hints." + key.substring(key.lastIndexOf('.') + 1)))));
        }
        if (previous == null) {
            player.sendMessage(messages.get("deploy.target"));
        }
    }

    /** Back to normal: seen by everyone, hurtable, on foot, at their own size and pace. */
    void reveal(Player player) {
        game.gadgets().release(player);
        Loadouts.natural(player);
        player.setInvulnerable(false);
        player.removePotionEffect(PotionEffectType.INVISIBILITY);
        player.setFlying(false);
        player.setAllowFlight(false);
        player.setCollidable(true);
        Bukkit.getOnlinePlayers().stream().filter(other -> !other.equals(player)).forEach(other -> other.showPlayer(game.plugin(), player));
    }

    void forget(Player player) {
        Optional.ofNullable(killCams.remove(player.getUniqueId())).ifPresent(BukkitRunnable::cancel);
        deployMenus.remove(player.getUniqueId());
        killers.remove(player.getUniqueId());
        refusals.remove(player.getUniqueId());
    }

    void clear() {
        killCams.values().forEach(BukkitRunnable::cancel);
        killCams.clear();
        killers.clear();
        deployMenus.clear();
        refusals.clear();
        remembered.clear();
        boarded.clear();
        controls.clear();
        landed.clear();
    }
}
