package me.blockcraft.sternenfront.game;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.game.PlayerReset;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.client.protocol.FireMode;
import me.blockcraft.common.message.Messages;
import me.blockcraft.sternenfront.config.FeelConfig;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.reinforcement.Reinforcement;
import me.blockcraft.sternenfront.reinforcement.ReinforcementRoster;
import me.blockcraft.sternenfront.menu.DeployMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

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
    /** The deploy screen's status line draws two digits, so no place counts higher than they can. */
    private static final long MAX_COUNTDOWN = 99;
    /** The default keys of a role's first and second ability, by whose width a control line is centred. */
    private static final List<String> CONTROL_KEYS = List.of("F", "Q");
    /** The client's bindings for those keys, which it names in the player's own language and layout. */
    private static final List<String> CONTROL_BINDINGS = List.of("key.swapOffhand", "key.drop");

    /**
     * What Minecraft's own language files call the default attack and use bindings. The server cannot know what a
     * client's binding is called, so a control line is centred as if it were the default one in the client's language.
     */
    private record ClickNames(String attack, String use) {
        static final ClickNames GERMAN = new ClickNames("Linksklick", "Rechtsklick");
        static final ClickNames ENGLISH = new ClickNames("Left Button", "Right Button");
    }

    private final SternenfrontGame game;
    private final SpawnSpots spawnSpots;
    private final FeelConfig feel;
    private final BattlePresentation presentation;
    private final Runnable sidebarChanged;
    private final Map<UUID, DeployMenu> deployMenus = new HashMap<>();
    /** Whose kill a dead player watches before they choose where to deploy. */
    private final Map<UUID, Killer> killers = new HashMap<>();
    private final KillCam killCam;
    /** The controls each player last read on their screen, so a landing explains them again only when they change. */
    private final Map<UUID, List<String>> controls = new HashMap<>();
    /** The controls queued for a player's screen in this life. A death before they showed leaves them untold. */
    private final Map<UUID, List<String>> briefing = new HashMap<>();
    private final Map<UUID, Spawn> remembered = new HashMap<>();
    /** Who has boarded for a deployment this round, whose next landing is no longer their first. */
    private final Set<UUID> boarded = new HashSet<>();
    /** Why the player's last click was refused, until their next click. */
    private final Map<UUID, java.util.function.Function<Messages, Component>> refusals = new HashMap<>();
    /** Whose confirmed paid unit got another spawn, by their click or the game's, which the screen says until their next click. */
    private final Set<UUID> retargeted = new HashSet<>();
    /** Who put each dead player on the deploy screen, for its header, until they land. */
    private final Map<UUID, java.util.function.Function<Messages, Component>> killerNames = new HashMap<>();
    /** How often each player has fallen this round, which picks the field manual's tip their deploy screen shows. */
    private final Map<UUID, Integer> falls = new HashMap<>();

    /** Why a spawn is closed to a side: a post it does not hold or where enemies are near, or the dropship outside its assault. */
    public enum Lock {
        ENEMY_POST, NEUTRAL_POST, THREATENED_POST, NO_ASSAULT;

        String messageKey() {
            return "deploy.refused." + name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    /** Where a choosing player stands: before the wait is over, free to deploy, or deploying on their own once it is. */
    public enum Stage { WAITING, READY, QUEUED }

    Deployment(SternenfrontGame game, SpawnSpots spawnSpots, FeelConfig feel, BattlePresentation presentation, Runnable sidebarChanged) {
        this.game = game;
        this.spawnSpots = spawnSpots;
        this.feel = feel;
        this.presentation = presentation;
        this.sidebarChanged = sidebarChanged;
        this.killCam = new KillCam(game, presentation, feel.killCam(), this);
    }

    /** Who killed a player, with the health they had left at that moment, which the kill cam shows however it changes. */
    private record Killer(UUID id, double health) { }

    void killedBy(Player victim, LivingEntity killer) {
        killers.put(victim.getUniqueId(), new Killer(killer.getUniqueId(), killer.getHealth()));
        killerNames.put(victim.getUniqueId(), game.nameOf(killer));
    }

    /** The field manual's tip for a fallen player's deploy screen, one after another with each fall. */
    public Optional<Component> tip(Player player) {
        var tips = game.messages(player).getLines("deploy.screen.tips");
        return Optional.ofNullable(falls.get(player.getUniqueId())).filter(ignored -> !tips.isEmpty())
                .map(fell -> tips.get((fell - 1) % tips.size()));
    }

    /** Who killed the player now choosing, if anyone did. */
    public Optional<Component> killer(Player player) {
        return Optional.ofNullable(killerNames.get(player.getUniqueId())).map(render -> render.apply(game.messages(player)));
    }

    /**
     * Off the field from the respawn on, so that nothing fights or draws them in the tick before their kill cam or deploy
     * screen begins.
     */
    void respawned(Player player) {
        briefing.remove(player.getUniqueId());
        falls.merge(player.getUniqueId(), 1, Integer::sum);
        game.fighter(player).choosing(Optional.of(newChoosing()));
        var killer = Optional.ofNullable(killers.remove(player.getUniqueId()));
        var body = killer.map(Killer::id).map(Bukkit::getEntity)
                .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast)
                .filter(game::onField).filter(ignored -> feel.killCam().ticks() > 0);
        Tasks.sync(game.plugin(), () -> body.ifPresentOrElse(by -> watchKiller(player, by, killer.orElseThrow().health()),
                () -> openScreen(player)));
    }

    /**
     * The kill cam, the same for a player's kill as for a bot's, with the deploy menu open over it from the respawn on,
     * so the wait for the next deploy runs meanwhile. The screen stays black until the camera is on the killer. Meanwhile
     * the player flies where the camera starts, which is what a client shows where the black does not reach it, as under a
     * shader pack: a player who cannot fly sinks below the death height, and the overview teleport that answers it,
     * acknowledged while the server holds them at the camera, fails the movement check every round trip.
     */
    private void watchKiller(Player player, LivingEntity killer, double health) {
        if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.isPlaying(player) || !game.choosing(player)) {
            return;
        }
        ghost(player);
        var start = killCam.film(player, killer, health);
        player.teleport(start.clone().subtract(0, player.getEyeHeight(), 0));
        presentation.black(player);
        BlockcraftApi.get().notifications().status(player, killCam.hint(player, killer, health));
        clearNotice(player);
        openDeploy(player);
    }

    /** At the overview once the kill cam's camera got there, or through black when it never found the killer. */
    void afterKillCam(Player player, boolean throughBlack) {
        if (throughBlack) {
            presentation.fadeIn(player, () -> settle(player));
        } else {
            settle(player);
        }
    }

    private void settle(Player player) {
        if (!player.isOnline() || game.phase() != GamePhase.INGAME || !game.isPlaying(player) || !deciding(player)) {
            return;
        }
        player.teleport(game.map().overview());
        if (player.getGameMode() == GameMode.SPECTATOR) {
            beginChoosing(player);
            return;
        }
        if (!menuOpen(player)) openDeploy(player);
        showChoosing(player, true);
    }

    private boolean menuOpen(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder(false) instanceof DeployMenu;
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
     * The first deployment of a round or of a late joiner: the deploy screen's unit view, with time to read it, since
     * this is where a player chooses whom to fight as. It has no wait, except for what is left of the round's opening
     * chat when the intro was skipped.
     */
    void beginFirst(Player player) {
        game.fighter(player).choosing(Optional.of(Fighter.Choosing.begin(game.tick() + game.startChatTicks(),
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
        killCam.stop(player);
        ghost(player);
        player.teleport(game.map().overview());
        fighter.choosing(Optional.of(fighter.choosing().orElseGet(this::newChoosing)));
        clearNotice(player);
        openDeploy(player);
        showChoosing(player, true);
    }

    /** Unseen, unhurt and flying, with only the deploy item. */
    private void ghost(Player player) {
        game.lowerAim(player);
        PlayerReset.reset(player, GameMode.ADVENTURE);
        player.setGlowing(false);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setCollidable(false);
        player.setInvulnerable(true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        Bukkit.getOnlinePlayers().stream().filter(other -> !other.equals(player)).forEach(other -> other.hidePlayer(game.plugin(), player));
        player.getInventory().setItem(DEPLOY_SLOT, game.loadouts().forViewer(player).deployItem());
        player.getInventory().setHeldItemSlot(DEPLOY_SLOT);
    }

    /**
     * The deploy menu. A spectator's clicks never reach it, so a player watching the kill cam waits where the camera is
     * while it is open.
     */
    public void openDeploy(Player player) {
        if (!deciding(player)) {
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) {
            if (!killCam.filming(player)) return;
            leaveCamera(player);
        }
        var menu = new DeployMenu(game, player);
        deployMenus.put(player.getUniqueId(), menu);
        menu.open(player);
    }

    /**
     * Into adventure mode where the kill cam's camera is. The server held the spectator there while the client stayed
     * where the shot began, and the teleport tells the client.
     */
    private void leaveCamera(Player player) {
        if (player.getGameMode() != GameMode.SPECTATOR) return;
        var camera = killCam.camera(player);
        ghost(player);
        camera.ifPresent(spot -> player.teleport(spot.subtract(0, player.getEyeHeight(), 0)));
    }

    /**
     * A click on a spawn's marker. A free class deploys there, at once when the wait is over, else as soon as it is. A
     * paid unit only takes the spawn as its destination, since the deploy button alone confirms a cost.
     */
    public void choose(Player player, Spawn spawn) {
        choose(player, spawn, true, false);
    }

    /** {@code button}: the deploy button's click, which confirms whatever is picked; a marker's follows {@link Fighter.Choosing#mark}. */
    private void choose(Player player, Spawn spawn, boolean remember, boolean button) {
        var fighter = game.fighterIfAny(player);
        var faction = game.factionOf(player);
        if (fighter.isEmpty() || fighter.get().choosing().isEmpty() || faction.isEmpty() || !deciding(player)) {
            return;
        }
        var lock = lock(faction.get(), spawn);
        if (lock.isPresent()) {
            refusals.put(player.getUniqueId(), messages -> refusal(lock.get(), spawn, messages));
            Sounds.MENU_DENY.play(player);
            refreshMenu(player);
            return;
        }
        if (remember) remembered.put(player.getUniqueId(), spawn);
        var before = fighter.get().choosing().get();
        var choosing = button ? before.choose(spawn) : before.mark(spawn);
        if (before.confirmed() && !choosing.confirmed()) retargeted.add(player.getUniqueId());
        fighter.get().choosing(Optional.of(choosing));
        if (choosing.confirmed() && game.tick() >= choosing.readyTick()) {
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

    /** Why {@code spawn} is closed. The star beside the map names the spawn to take instead. */
    private Component refusal(Lock lock, Spawn spawn, Messages messages) {
        return spawn instanceof Spawn.Post post && post.index() >= 0 && post.index() < game.posts().size()
                ? messages.get(lock.messageKey(), game.posts().name(post.index(), messages)) : messages.get(lock.messageKey());
    }

    /** Why the player's last click was refused, which the deploy screen shows until their next click. */
    public Optional<Component> refusal(Player player) {
        return Optional.ofNullable(refusals.get(player.getUniqueId())).map(render -> render.apply(game.messages(player)));
    }

    /** A unit the player clicked and cannot take: the deploy screen says why, as it does for a spawn. */
    void refuse(Player player, Component reason) {
        refusals.put(player.getUniqueId(), messages -> reason);
        Sounds.MENU_DENY.play(player);
        refreshMenu(player);
    }

    /** Whether a confirmed paid unit got another spawn since the player's last click, which costs it the confirmation. */
    public boolean retargeted(Player player) {
        return retargeted.contains(player.getUniqueId());
    }

    /** A new click answers the last one's notice. */
    public void clearNotice(Player player) {
        refusals.remove(player.getUniqueId());
        retargeted.remove(player.getUniqueId());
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

    public Stage stage(Player player) {
        return game.fighterIfAny(player).flatMap(Fighter::choosing).filter(Fighter.Choosing::confirmed).isPresent() ? Stage.QUEUED
                : waitSeconds(player) > 0 ? Stage.WAITING : Stage.READY;
    }

    /**
     * The one countdown every place shows: the seconds until the player may deploy, and once they may, until the timer
     * deploys them.
     */
    public long countdown(Player player) {
        return Math.min(MAX_COUNTDOWN, stage(player) == Stage.READY ? autoSeconds(player) : waitSeconds(player));
    }

    /**
     * When the player deploys: once the wait is over, then by the timer as their free class at the suggested spawn, or
     * on their own once queued.
     */
    public Component status(Player player) {
        return status(player, Formatter.number("seconds", countdown(player)));
    }

    /** {@link #status(Player)} with {@code seconds} in place of the countdown, for the screen that draws it apart. */
    public Component status(Player player, TagResolver seconds) {
        var faction = game.factionOf(player);
        var unit = faction.map(side -> game.messages(player).get(game.fighter(player).combatClass().messageKey(side) + ".short"));
        var target = faction.map(side -> targetName(suggested(player), game.messages(player)));
        return game.messages(player).get("deploy.status-" + stage(player).name().toLowerCase(Locale.ROOT), seconds,
                Placeholder.component("unit", unit.orElse(Component.empty())), Placeholder.component("target", target.orElse(Component.empty())));
    }

    private Component targetName(Spawn spawn, Messages messages) {
        return switch (spawn) {
            case Spawn.Headquarters ignored -> messages.get("deploy.screen.target.headquarters");
            case Spawn.Post post -> messages.get("deploy.screen.target.post", game.posts().name(post.index(), messages));
            case Spawn.Dropship ignored -> messages.get("deploy.screen.target.dropship", Placeholder.unparsed("letter",
                    game.front().map(front -> Posts.letter(front.post())).orElse("")));
        };
    }

    /** The free class the timer deploys the player as, whatever they picked and did not confirm. */
    public TagResolver fallback(Player player) {
        var name = game.factionOf(player).map(faction -> game.messages(player).get(game.fighter(player).combatClass().messageKey(faction) + ".short"));
        return Placeholder.component("class", name.orElse(Component.empty()));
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

    /** The order a deploy screen opened now shows, which its button confirms. */
    public Optional<Fighter.Choosing.Order> order(Player player) {
        return game.fighterIfAny(player).flatMap(Fighter::choosing).map(choosing -> choosing.order(suggested(player)));
    }

    /**
     * A click on the deploy button of a screen that showed {@code displayed}. An order that changed since, as when its
     * spawn closed in the moment of the click, is not confirmed and costs nothing: the screen shows the new one, says
     * so for a paid one, and waits for another click.
     */
    public void confirm(Player player, Fighter.Choosing.Order displayed) {
        var choosing = game.fighterIfAny(player).flatMap(Fighter::choosing);
        if (choosing.isEmpty() || !deciding(player)) {
            return;
        }
        if (choosing.get().confirm(displayed, choosing.get().order(suggested(player))).isPresent()) {
            choose(player, displayed.spawn(), false, true);
        } else {
            if (choosing.get().paid()) retargeted.add(player.getUniqueId());
            Sounds.MENU_DENY.play(player);
            refreshMenu(player);
        }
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
        fighter.choosing().ifPresent(choosing -> {
            if (lostConfirmedSpawn(player, choosing)) {
                var replacement = recommended(player);
                fighter.choosing(Optional.of(choosing.reroute(replacement)));
                refusals.remove(player.getUniqueId());
                retargeted.add(player.getUniqueId());
                Sounds.MENU_DENY.play(player);
                if (!menuOpen(player)) {
                    player.sendMessage(game.messages(player).get("deploy.rerouted", Placeholder.component("target", targetName(replacement, game.messages(player))),
                            Placeholder.component("unit", paidName(choosing, game.messages(player)))));
                }
                showChoosing(player);
            } else if (choosing.manualReady(game.tick())) {
                deploy(player, choosing.chosen().orElseThrow());
            } else if (game.tick() >= choosing.autoTick()) {
                deploy(player, suggested(player));
            }
        });
    }

    /**
     * Whether the spawn a paid unit was confirmed for closed while the player can still confirm another. The cost was
     * confirmed for that spawn alone, so the order must not follow to the spawn the game would pick instead.
     */
    private boolean lostConfirmedSpawn(Player player, Fighter.Choosing choosing) {
        return choosing.confirmed() && choosing.paid() && deciding(player) && game.factionOf(player)
                .filter(faction -> choosing.chosen().filter(spawn -> !available(faction, spawn)).isPresent()).isPresent();
    }

    void showChoosing(Player player) {
        showChoosing(player, menuOpen(player));
    }

    /** {@code menu}: the deploy menu is open or opens this tick, so the line need not say how to open it. */
    private void showChoosing(Player player, boolean menu) {
        var fighter = game.fighterIfAny(player);
        if (fighter.isEmpty() || fighter.get().choosing().isEmpty() || player.getGameMode() == GameMode.SPECTATOR
                || presentation.deploying(player)) {
            return;
        }
        var closed = game.messages(player).get("deploy.status-closed", Placeholder.component("status", status(player)));
        BlockcraftApi.get().notifications().status(player, menu ? status(player) : overWorld(player, closed, UiFont.width(closed)));
        refreshMenu(player);
    }

    /**
     * {@code line}, {@code width} pixels wide, for the action bar of a player who looks at the battle with no menu over
     * it: on the pack's dark plate, since the scenery behind it may be any colour.
     */
    Component overWorld(Player player, Component line, int width) {
        return BlockcraftApi.get().resourcePack().applied(player) ? UiFont.backed(UiFont.measured(line), width) : line;
    }

    void refreshMenu(Player player) {
        Optional.ofNullable(deployMenus.get(player.getUniqueId())).ifPresent(DeployMenu::refresh);
    }

    private static long seconds(long ticks) {
        return Math.max(0, (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
    }

    void deploy(Player player, Spawn wanted) {
        if (!deployable(player)) return;
        leaveCamera(player);
        killCam.stop(player);
        if (deployMenus.remove(player.getUniqueId()) != null) Menu.close(player);
        player.getInventory().setItem(DEPLOY_SLOT, null);
        BlockcraftApi.get().notifications().status(player, Component.empty());
        presentation.deploy(player, () -> board(player, wanted));
    }

    /** Where a lander set the player down, which stands in for a spot of the spawn it came down at. */
    private record Landed(Spawn spawn, Location spot) { }

    /**
     * Into a lander bound for the spawn the player gets now, which sets them down there, or onto that spawn at once
     * where none can come down. Their deployment checks that spawn again when the lander sets them down.
     */
    private void board(Player player, Spawn wanted) {
        var faction = game.factionOf(player);
        if (!deployable(player) || faction.isEmpty()) {
            return;
        }
        var spawn = stillOpen(player, faction.get(), wanted);
        if (!presentation.land(player, faction.get(), spawn, spot(faction.get(), spawn), boarded.add(player.getUniqueId()),
                spot -> deployNow(player, spawn, Optional.of(new Landed(spawn, spot))))) {
            deployNow(player, spawn, Optional.empty());
        }
    }

    /**
     * {@code wanted}, or the spawn that stands in for it once it closed, which the chat says. The player can no longer
     * confirm anything by then, so a paid unit confirmed for {@code wanted} is dropped and they land as their free class.
     */
    private Spawn stillOpen(Player player, Faction faction, Spawn wanted) {
        var spawn = BattlePlan.resolve(wanted, candidate -> available(faction, candidate), recommended(player));
        if (spawn.equals(wanted)) {
            return spawn;
        }
        var fighter = game.fighter(player);
        var unpaid = fighter.choosing().filter(choosing -> choosing.confirmed() && choosing.paid());
        fighter.choosing(fighter.choosing().map(choosing -> choosing.reroute(spawn)));
        player.sendMessage(unpaid.map(choosing -> game.messages(player).get("deploy.lost-paid", fallback(player),
                Placeholder.component("unit", paidName(choosing, game.messages(player))))).orElseGet(() -> game.messages(player).get("deploy.lost")));
        return spawn;
    }

    private Component paidName(Fighter.Choosing choosing, Messages messages) {
        return choosing.hero().map(hero -> game.heroes().name(hero, messages))
                .or(() -> choosing.reinforcement().map(unit -> game.reinforcementUnits().name(unit, messages))).orElse(Component.empty());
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
        var messages = game.messages(player);
        game.combat().forget(player);
        player.leaveVehicle();
        var spawn = stillOpen(player, faction.get(), wanted);
        var spot = landed.filter(at -> at.spawn().equals(spawn)).map(Landed::spot).orElseGet(() -> spot(faction.get(), spawn));
        if (landed.isEmpty() && !(spawn instanceof Spawn.Dropship)) {
            presentation.arrive(faction.get(), spot);
        }
        var picked = game.fighter(player).choosing().flatMap(Fighter.Choosing::confirmedReinforcement);
        if (picked.isPresent()) {
            var unit = picked.get();
            var result = game.reinforcementUnits().roster().deploy(player.getUniqueId(), faction.get(), unit,
                    () -> enter(player, faction.get(), spot, spawn, picked));
            var localized = game.messages(player);
            if (result == ReinforcementRoster.Deployment.DEPLOYED) {
                var entered = localized.get("reinforcement.entered", Placeholder.component("unit", game.reinforcementUnits().name(unit, localized)));
                if (!game.brief(player, List.of(Minimap.Line.of(entered)))) player.sendMessage(entered);
                return;
            }
            if (result == ReinforcementRoster.Deployment.FAILED) {
                deploymentFailed(player);
                return;
            }
            player.sendMessage(localized.get("reinforcement.missed", Placeholder.component("unit", game.reinforcementUnits().name(unit, localized))));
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
        player.sendMessage(game.messages(player).get("reinforcement.deployment-failed"));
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
            player.sendMessage(PaperLanguage.messages(messages, player).get("hero.missed", Placeholder.component("hero", heroes.name(picked.get(), game.messages(player)))));
        }
        if (deployMenus.remove(player.getUniqueId()) != null) {
            Menu.close(player);
        }
        reveal(player);
        PlayerReset.reset(player, GameMode.ADVENTURE);
        config.combat().apply(player);
        fighter.deployed(config.heat(), game.tick() + config.respawn().protectionSeconds() * TICKS_PER_SECOND, hero);
        game.link().life(player, fighter, faction);
        fighter.reinforcement(unit);
        fighter.hurt(game.tick());
        hero.ifPresentOrElse(chosen -> {
            heroes.equip(player, faction, chosen, game.tick());
            Bukkit.getOnlinePlayers().stream().filter(other -> !other.equals(player)).forEach(other -> {
                var localized = game.messages(other);
                other.sendMessage(localized.get("hero.entered", SternenfrontGame.factionName(faction, localized),
                        Placeholder.component("hero", heroes.name(chosen, localized)), Placeholder.unparsed("player", player.getName())));
            });
            game.heroEntered(player, faction, chosen);
        }, () -> unit.ifPresentOrElse(chosen -> game.reinforcementUnits().equip(player, chosen),
                () -> {
                    game.loadouts().equip(player, faction, fighter.combatClass(), fighter.classBlaster(faction, fighter.combatClass()));
                    game.rememberClass(player, fighter.combatClass());
                }));
        player.getInventory().setHeldItemSlot(0);
        player.setFoodLevel(20);
        player.setSaturation(20);
        Sounds.TELEPORT.play(player);
        // The landing's line would fade out over the first chat lines; the combat HUD takes the action bar from here.
        BlockcraftApi.get().notifications().status(player, Component.empty());
        killerNames.remove(player.getUniqueId());
        game.landed(player);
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
                        : game.config().stats(blaster).mode() == FireMode.AUTOMATIC ? "deploy.automatic-controls" : "deploy.blaster-controls"));
        var told = new ArrayList<>(keys);
        weapon.ifPresent(told::add);
        var id = player.getUniqueId();
        if (told.equals(controls.get(id)) || told.equals(briefing.get(id))) return;
        boolean first = !controls.containsKey(id) && !briefing.containsKey(id);
        var defaults = player.locale().getLanguage().equals("de") ? ClickNames.GERMAN : ClickNames.ENGLISH;
        var localized = game.messages(player);
        var bound = controlLines(localized, weapon, keys, CONTROL_BINDINGS.stream().<Component>map(Component::keybind).toList(),
                Component.keybind("key.attack"), Component.keybind("key.use"));
        var assumed = controlLines(localized, weapon, keys, CONTROL_KEYS.stream().<Component>map(Component::text).toList(),
                Component.text(defaults.attack()), Component.text(defaults.use()));
        var lines = new ArrayList<Minimap.Line>();
        for (int index = 0; index < bound.size(); index++) {
            lines.add(new Minimap.Line(bound.get(index), UiFont.width(assumed.get(index))));
        }
        if (first && postToHeadFor(player).isPresent()) {
            lines.add(Minimap.Line.of(localized.get("deploy.target")));
        }
        briefing.put(id, told);
        if (!game.brief(player, lines, () -> told(id, told))) {
            bound.forEach(player::sendMessage);
            told(id, told);
        }
    }

    private void told(UUID id, List<String> told) {
        controls.put(id, told);
        briefing.remove(id, told);
    }

    /**
     * What the weapon's clicks do and which key each ability is on by the name its tile has, a line each. {@code named},
     * {@code attack} and {@code use} name the keys: the client's own bindings for the line a player reads, and the
     * default ones' names for the width the line is centred by.
     */
    private static List<Component> controlLines(Messages messages, Optional<String> weapon, List<String> keys, List<Component> named,
                                         Component attack, Component use) {
        var lines = new ArrayList<Component>();
        weapon.ifPresent(key -> lines.add(messages.get(key, Placeholder.component("attack", attack), Placeholder.component("use", use))));
        var abilities = new ArrayList<Component>();
        for (int index = 0; index < Math.min(keys.size(), named.size()); index++) {
            var key = keys.get(index);
            abilities.add(messages.get("deploy.controls", Placeholder.component("key", named.get(index)),
                    Placeholder.component("ability", messages.get(key + ".name"))));
        }
        if (!abilities.isEmpty()) {
            lines.add(Component.join(JoinConfiguration.separator(messages.get("deploy.controls-gap")), abilities));
        }
        return lines;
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
        killCam.stop(player);
        deployMenus.remove(player.getUniqueId());
        briefing.remove(player.getUniqueId());
        killers.remove(player.getUniqueId());
        killerNames.remove(player.getUniqueId());
        falls.remove(player.getUniqueId());
        clearNotice(player);
    }

    void clear() {
        killCam.clear();
        killers.clear();
        killerNames.clear();
        falls.clear();
        deployMenus.clear();
        refusals.clear();
        retargeted.clear();
        remembered.clear();
        boarded.clear();
        controls.clear();
        briefing.clear();
    }
}
