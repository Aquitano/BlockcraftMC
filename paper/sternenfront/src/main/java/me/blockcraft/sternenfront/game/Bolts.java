package me.blockcraft.sternenfront.game;

import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.sternenfront.appearance.Displays;
import me.blockcraft.sternenfront.combat.BattleEffects;
import me.blockcraft.sternenfront.combat.Guard;
import me.blockcraft.sternenfront.hero.Sabers;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;

/**
 * The bolts in flight. Each moves {@code speed} blocks a tick along a straight line and stops at the first wall or
 * enemy on the way. Teammates, deploying players and spectators are not in the way; a marked target of the map is, and
 * hears of it through a {@link TargetShotEvent}. A player's bolt meets the fighters where that player saw them, as
 * {@link LagCompensation} rewinds. The client mods draw every bolt: the shooter's mod drew a player's blaster bolt the
 * moment they fired, and every other mod in range hears of each bolt as it leaves and where it stopped. The bolt's model
 * here is hidden from every player and stays for match recordings.
 */
public final class Bolts {

    private static final double HIT_SIZE = 0.1;
    /**
     * Where a bolt's model first shows, ahead of the eyes. Seen end-on from there its tail covers the crosshair for a
     * tick, half as wide for each doubling; below a blaster's speed, so the first move still carries it away. Its
     * shooter's glow starts there too.
     */
    private static final double VISUAL_LEAD = 4;
    private static final double PARRY_CLEARANCE = 0.8;
    /** A hitscan shot that ends nearer the eyes leaves no tracer. */
    private static final double SHORTEST_TRACER = 1.4;
    static final float MODEL_LENGTH = 1.22f;
    private static final double HEAD_BELOW_EYES = 0.25;
    private static final float IMPACT_VOLUME = 0.6f;
    private static final double HEAVY_IMPACT_LIFT = 0.15;

    /** What a bolt met this tick: a map's marked target, a fighter nearer than it, or neither. */
    private record Struck(RayTraceResult mark, Optional<LagCompensation.Hit> fighter) {
        static final Struck NOTHING = new Struck(null, Optional.empty());
    }

    /**
     * {@code rewind} is how many ticks behind the server the shooter saw the other fighters; {@code sequence} numbers
     * the client shot whose bolt the shooter's client drew itself.
     */
    private record Shot(Faction faction, Blaster blaster, double damage, double headshot, double speed, double rewind,
                        OptionalInt sequence) {

        boolean drawn() {
            return sequence.isPresent();
        }
    }

    /** {@code viewers} are the players whose mods were told of it, who hear where it stopped. */
    private static final class Bolt {
        private final int id;
        private final LivingEntity shooter;
        private final Shot shot;
        private final Vector direction;
        private final BattleEffects.Muzzle muzzle;
        private final ItemDisplay display;
        private Location position;
        private final double range;
        private double left;
        private double seen;
        private List<Player> viewers = List.of();

        private Bolt(int id, LivingEntity shooter, Shot shot, Location position, Vector direction, BattleEffects.Muzzle muzzle,
                     double range, ItemDisplay display, double seen) {
            this.id = id;
            this.shooter = shooter;
            this.shot = shot;
            this.position = position;
            this.direction = direction;
            this.muzzle = muzzle;
            this.range = range;
            this.left = range;
            this.display = display;
            this.seen = seen;
        }
    }

    private final SternenfrontGame game;
    private final WeaponHandling handling;
    private final LagCompensation lag;
    private final List<Bolt> flying = new ArrayList<>();
    /** Counts down, so no bolt's id is ever a client's shot sequence, which counts up from 0. */
    private int nextId = -1;

    public Bolts(SternenfrontGame game) {
        this.game = game;
        handling = game.handling();
        lag = new LagCompensation(LagCompensation.Settings.from(game.plugin().getConfig().getConfigurationSection("combat.lag-compensation")));
    }

    /**
     * The bolt of the shot numbered {@code sequence} that a player's client mod fired and drew along {@code direction}; a
     * precise long rifle's arrives at once.
     */
    public void fireClientShot(Player shooter, int sequence, Faction faction, Blaster blaster, Blaster.Stats stats, Vector direction,
                               BattleEffects.Muzzle muzzle) {
        boolean hitscan = blaster.isLongRifle() && game.combat().config().precisionHitscan();
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), hitscan ? stats.range() : stats.speed(),
                lag.rewind(shooter), OptionalInt.of(sequence)), shooter.getEyeLocation(), direction, muzzle, stats.range(), hitscan);
    }

    public void fire(LivingEntity shooter, Faction faction, Blaster blaster, Blaster.Stats stats, Vector direction,
                     BattleEffects.Muzzle muzzle) {
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), stats.speed(), lag.rewind(shooter),
                OptionalInt.empty()), shooter.getEyeLocation(), direction, muzzle, stats.range(), false);
    }

    /** One bolt from a muzzle other than the shooter's eyes, as a vehicle's gun has, which flashes on its own. */
    public void fire(LivingEntity shooter, Faction faction, Blaster blaster, Blaster.Stats stats, Location muzzle, Vector direction) {
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), stats.speed(), lag.rewind(shooter),
                OptionalInt.empty()), muzzle, direction, BattleEffects.Muzzle.dark(muzzle), stats.range(), false);
    }

    /**
     * A shot comes between ticks or after this tick's bolts moved, when the fighters already stand about where the coming
     * tick records them, so that tick is the present its rewind counts back from.
     */
    private void launch(LivingEntity shooter, Shot shot, Location from, Vector direction, BattleEffects.Muzzle muzzle, double range,
                        boolean instant) {
        double seen = game.tick() + 1 - shot.rewind();
        game.distantBattle().shot(shot.faction(), from, shot.blaster().shotSound());
        if (shooter instanceof Player player) {
            game.analytics().playerShot(player);
        }
        if (instant) {
            step(new Bolt(nextId--, shooter, shot, from.clone(), direction.clone(), muzzle, range, null, seen));
            return;
        }
        var look = game.effects().config().bolt();
        var shown = from.clone().add(direction.clone().multiply(VISUAL_LEAD)).setDirection(direction);
        var display = Displays.item(shown, boltItem(shot.faction()), spawned -> {
            spawned.setBrightness(Displays.LIT);
            spawned.setTeleportDuration(1);
            spawned.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(look.width(), look.width(), look.length()), new Quaternionf().rotationY((float) Math.PI)));
            Displays.onlyRecorded(game.plugin(), spawned);
        });
        var bolt = new Bolt(nextId--, shooter, shot, from.clone(), direction.clone(), muzzle, range, display, seen);
        tell(bolt, range, false);
        flying.add(bolt);
        if (!shot.drawn() && shooter instanceof Player player) {
            game.effects().ownBolt(player, shown, shot.faction());
        }
    }

    /** Tells every mod in range of the bolt's first {@code length} blocks of it, but the one that drew it. */
    private void tell(Bolt bolt, double length, boolean hitscan) {
        bolt.viewers = game.link().bolt(bolt.id, bolt.shooter, bolt.shot.drawn(), bolt.position, bolt.direction, bolt.muzzle,
                bolt.shot.speed(), length, hitscan, bolt.shot.faction());
    }

    public void tick() {
        lag.record(game.tick(), game.targets());
        var bolts = List.copyOf(flying);
        flying.clear();
        for (var bolt : bolts) {
            if (step(bolt)) {
                flying.add(bolt);
            } else {
                bolt.display.remove();
            }
        }
    }

    /** Moves the bolt one tick; false once it hit something or ran out of range. */
    private boolean step(Bolt bolt) {
        var world = bolt.position.getWorld();
        double step = Math.min(bolt.shot.speed(), bolt.left);
        var start = bolt.position.toVector();
        var solid = FurnitureSolids.trace(bolt.position, bolt.direction, step);
        var wall = solid == null ? null : solid.result();
        double reach = wall == null ? step : wall.getHitPosition().distance(start);
        var struck = reach <= 0 ? Struck.NOTHING : struck(bolt, start, reach);
        var mark = struck.mark();
        var fighter = struck.fighter();
        double travelled = fighter.map(hit -> hit.at().distance(start))
                .orElse(mark == null ? reach : mark.getHitPosition().distance(start));
        if (bolt.display == null) {
            arrived(bolt, travelled);
        }
        passBy(bolt, start, travelled, fighter.map(LagCompensation.Hit::victim));
        if (fighter.isPresent()) {
            var at = fighter.get().at().toLocation(world);
            game.effects().boltHit(at, bolt.shot.faction(), fighter.get().victim());
            strike(bolt, fighter.get(), at, travelled);
            stopped(bolt, travelled);
            return false;
        }
        if (mark != null && mark.getHitEntity() instanceof Interaction target) {
            var at = mark.getHitPosition().toLocation(world);
            game.effects().boltOnTarget(at, bolt.shot.faction());
            impact(bolt, at);
            if (bolt.shooter instanceof Player player && player.isOnline()) {
                Bukkit.getPluginManager().callEvent(new TargetShotEvent(target, player));
            }
            stopped(bolt, travelled);
            return false;
        }
        if (wall != null || bolt.left - step <= 0) {
            var at = bolt.position.clone().add(bolt.direction.clone().multiply(travelled));
            if (wall != null) {
                var face = wall.getHitBlockFace();
                var normal = face == null ? bolt.direction.clone().multiply(-1) : face.getDirection();
                if (face != null && face.isCartesian() && !solid.furniture()) {
                    game.link().impact(at, face, bolt.shot.faction());
                }
                boolean shield = game.gadgets().impact(wall.getHitBlock(), at, bolt.direction)
                        || game.fieldObjectives().impact(wall.getHitBlock(), at, normal);
                game.effects().boltOnWall(at, normal, wall.getHitBlock(), shield, bolt.shot.faction());
                impact(bolt, at.clone().add(normal.clone().multiply(HEAVY_IMPACT_LIFT)));
            } else {
                game.effects().boltFizzle(at);
            }
            stopped(bolt, travelled);
            return false;
        }
        bolt.position = bolt.position.add(bolt.direction.clone().multiply(step));
        bolt.left -= step;
        bolt.seen++;
        bolt.display.teleport(bolt.position.clone().setDirection(bolt.direction));
        return true;
    }

    /**
     * Players' shots meet the fighters where the shooter saw them; terrain and map targets stand still and stay live. A
     * shot without rewind finds the nearer of a target and a fighter in one trace.
     */
    private Struck struck(Bolt bolt, Vector start, double reach) {
        Predicate<LivingEntity> hittable = target -> game.hittable(bolt.shot.faction(), target);
        var world = bolt.position.getWorld();
        if (bolt.shot.rewind() > 0) {
            var mark = world.rayTraceEntities(bolt.position, bolt.direction, reach, HIT_SIZE, Bolts::isTarget);
            return new Struck(mark, lag.trace(start, bolt.direction, reach, HIT_SIZE, bolt.seen, hittable)
                    .filter(hit -> mark == null || hit.at().distanceSquared(start) < mark.getHitPosition().distanceSquared(start)));
        }
        var hit = world.rayTraceEntities(bolt.position, bolt.direction, reach, HIT_SIZE,
                entity -> isTarget(entity) || entity instanceof LivingEntity target && hittable.test(target));
        if (hit == null) {
            return Struck.NOTHING;
        }
        return hit.getHitEntity() instanceof LivingEntity victim
                ? new Struck(null, Optional.of(new LagCompensation.Hit(victim, hit.getHitPosition(), victim.getEyeLocation().getY())))
                : new Struck(hit, Optional.empty());
    }

    private void strike(Bolt bolt, LagCompensation.Hit hit, Location at, double travelled) {
        var victim = hit.victim();
        game.analytics().hit(bolt.shooter, victim);
        double damage = handling.damage(bolt.shot.damage(), bolt.range - bolt.left + travelled, bolt.range);
        var guard = victim instanceof Player player ? game.combat().block(player, bolt.direction, damage)
                : Guard.Result.NONE;
        if (victim instanceof Player blocker && (guard == Guard.Result.BLOCK || guard == Guard.Result.PARRY)) {
            game.link().deflected(blocker, at, guard == Guard.Result.PARRY);
        }
        if (guard == Guard.Result.BLOCK) {
            return;
        }
        if (victim instanceof Player player && guard == Guard.Result.PARRY) {
            var back = bolt.shooter.isValid() && bolt.shooter.getWorld().equals(at.getWorld())
                    ? bolt.shooter.getEyeLocation().toVector().subtract(at.toVector()).normalize()
                    : bolt.direction.clone().multiply(-1);
            var faction = game.factionOf(victim).orElse(bolt.shot.faction().enemy());
            var shot = new Shot(faction, bolt.shot.blaster(), bolt.shot.damage(), bolt.shot.headshot(), bolt.shot.speed(), 0,
                    OptionalInt.empty());
            var from = at.clone().add(back.clone().multiply(PARRY_CLEARANCE));
            launch(victim, shot, from, back, BattleEffects.Muzzle.dark(from), game.config().stats(shot.blaster()).range(), false);
            game.deflected(player, at);
            return;
        }
        boolean head = game.speeders().faction(victim).isEmpty() && at.getY() >= hit.eyeY() - HEAD_BELOW_EYES;
        impact(bolt, at);
        game.boltHit(bolt.shooter, bolt.shot.blaster(), victim, damage * (head ? bolt.shot.headshot() : 1),
                head && bolt.shot.headshot() > 1, bolt.direction);
    }

    /** Tells every mod that drew the bolt how far along its line it stopped, {@code travelled} into this tick's move. */
    private void stopped(Bolt bolt, double travelled) {
        double distance = bolt.range - bolt.left + travelled;
        if (bolt.shooter instanceof Player player && bolt.shot.sequence().isPresent()) {
            game.link().stopped(player, bolt.shot.sequence().getAsInt(), distance);
        }
        game.link().stopped(bolt.viewers, bolt.id, distance);
    }

    /** A repeater's bolt bursts where it lands; any other only sizzles. */
    private void impact(Bolt bolt, Location at) {
        if (bolt.shot.blaster().repeater()) {
            game.effects().heavyImpact(at);
            SoundCue.BOLT_HEAVY_IMPACT.play(at, game.effects().config().heavyBlaster().impactVolume());
        } else {
            SoundCue.BOLT_IMPACT.play(at, IMPACT_VOLUME);
        }
    }

    /** A hitscan shot is told to the mods once it is known how far it went; a recording gets its tracer. */
    private void arrived(Bolt bolt, double length) {
        tell(bolt, length, true);
        if (length > SHORTEST_TRACER) {
            var end = bolt.position.clone().add(bolt.direction.clone().multiply(length));
            game.effects().tracer(bolt.shooter, bolt.direction, boltItem(bolt.shot.faction()), MODEL_LENGTH, end);
        }
    }

    /**
     * Enemies whose eyes the bolt passed within the near-miss radius this tick, other than one it hit: a player hears it
     * whizz by from its nearest point, and a bot is suppressed. Each tick covers the next stretch of its flight, so each
     * pass counts once.
     */
    private void passBy(Bolt bolt, Vector start, double length, Optional<LivingEntity> struck) {
        double radius = game.feedback().nearMissRadius();
        var world = bolt.position.getWorld();
        var enemy = bolt.shot.faction().enemy();
        for (var fighter : game.combatants()) {
            if (fighter.equals(bolt.shooter) || struck.filter(fighter::equals).isPresent()
                    || game.factionOf(fighter).filter(enemy::equals).isEmpty() || !fighter.getWorld().equals(world)) {
                continue;
            }
            var toEye = fighter.getEyeLocation().toVector().subtract(start);
            double along = toEye.dot(bolt.direction);
            if (along <= 0 || along > length) {
                continue;
            }
            double gap = Math.sqrt(Math.max(0, toEye.lengthSquared() - along * along));
            if (gap >= radius) {
                continue;
            }
            if (fighter instanceof Player player) {
                game.feedback().nearMiss(player, start.clone().add(bolt.direction.clone().multiply(along)).toLocation(world), 1 - gap / radius);
            } else {
                game.bots().passedBy(fighter, 1 - gap / radius, game.tick());
            }
        }
    }

    private static boolean isTarget(Entity entity) {
        return entity instanceof Interaction target && target.getPersistentDataContainer().has(TargetShotEvent.MARK);
    }

    /** The faction's bolt model, tinted in its colour, which the client mod glows in. */
    private static ItemStack boltItem(Faction faction) {
        var model = faction == Faction.KOLONIEN ? PackModel.STERNENFRONT_BOLT_KOLONIEN : PackModel.STERNENFRONT_BOLT_HEGEMONIE;
        var item = model.item().build();
        Sabers.tint(item, model, faction.bolt());
        return item;
    }

    /** Every bolt in flight stops where it is, in the mods that draw it as well. */
    public void halt() {
        flying.forEach(bolt -> stopped(bolt, 0));
        clear();
    }

    public void clear() {
        flying.forEach(bolt -> bolt.display.remove());
        flying.clear();
        lag.clear();
    }
}
