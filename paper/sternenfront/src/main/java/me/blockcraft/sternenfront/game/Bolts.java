package me.blockcraft.sternenfront.game;

import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.api.pack.PackModel;
import me.blockcraft.sternenfront.appearance.Displays;
import me.blockcraft.sternenfront.combat.Guard;
import me.blockcraft.sternenfront.hero.Sabers;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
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
 * The bolts in flight. Each moves {@code speed} blocks a tick along a straight line, stops at the first wall or
 * enemy on the way and shows as a bright model in its faction's colour with a trail of the same colour. Teammates,
 * deploying players and spectators are not in the way; a marked target of the map is, and hears of it through a
 * {@link TargetShotEvent}. A player's bolt meets the fighters where that player saw them, as {@link LagCompensation}
 * rewinds. A player's blaster bolt was drawn by their client mod the moment they fired, so that player is shown none of
 * it, and the mod hears where it stopped.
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
    private static final double TRAIL_CLEAR_OF_EYES = 1.4;
    private static final double CLEAR_OF_EYES = 2.5;
    /** How far the client draws a particle that is not forced. */
    private static final double UNFORCED_RANGE = 32;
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

    private static final class Bolt {
        private final LivingEntity shooter;
        private final Shot shot;
        private final Vector direction;
        private final ItemDisplay display;
        private Location position;
        private final double range;
        private double left;
        private double nextDot = TRAIL_CLEAR_OF_EYES;
        private int dots;
        private double seen;

        private Bolt(LivingEntity shooter, Shot shot, Location position, Vector direction, double range, ItemDisplay display,
                     double seen) {
            this.shooter = shooter;
            this.shot = shot;
            this.position = position;
            this.direction = direction;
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

    public Bolts(SternenfrontGame game) {
        this.game = game;
        handling = game.handling();
        var config = game.plugin().getConfig();
        lag = new LagCompensation(LagCompensation.Settings.from(config.getConfigurationSection("combat.lag-compensation")),
                ClientLink.shotRules(config).followUpRewindTicks());
    }

    /**
     * The bolt of the shot numbered {@code sequence} that a player's client mod fired and drew along {@code direction}; a
     * precise long rifle's arrives at once. A bolt that counts as fired {@code ticksLate} ticks before it arrived leaves
     * from where the shooter stood then and meets the fighters where they stood then.
     */
    public void fireClientShot(Player shooter, int sequence, Faction faction, Blaster blaster, Blaster.Stats stats, Vector direction,
                               int ticksLate) {
        boolean hitscan = blaster.isLongRifle() && game.combat().config().precisionHitscan();
        double rewind = lag.rewind(shooter, ticksLate);
        var eyes = shooter.getEyeLocation();
        var from = rewind > 0 && ticksLate > 0
                ? lag.eyes(shooter, game.tick() + 1 - ticksLate).map(seen -> seen.toLocation(eyes.getWorld(), eyes.getYaw(), eyes.getPitch())).orElse(eyes)
                : eyes;
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), hitscan ? stats.range() : stats.speed(),
                rewind, OptionalInt.of(sequence)), from, direction, stats.range(), hitscan);
    }

    public void fire(LivingEntity shooter, Faction faction, Blaster blaster, Blaster.Stats stats, Vector direction) {
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), stats.speed(), lag.rewind(shooter),
                OptionalInt.empty()), shooter.getEyeLocation(), direction, stats.range());
    }

    /** One bolt from a muzzle other than the shooter's eyes, as a vehicle's gun has. */
    public void fire(LivingEntity shooter, Faction faction, Blaster blaster, Blaster.Stats stats, Location muzzle, Vector direction) {
        launch(shooter, new Shot(faction, blaster, stats.damage(), stats.headshot(), stats.speed(), lag.rewind(shooter),
                OptionalInt.empty()), muzzle, direction, stats.range());
    }

    private void launch(LivingEntity shooter, Shot shot, Location from, Vector direction, double range) {
        launch(shooter, shot, from, direction, range, false);
    }

    /**
     * A shot comes between ticks or after this tick's bolts moved, when the fighters already stand about where the coming
     * tick records them, so that tick is the present its rewind counts back from.
     */
    private void launch(LivingEntity shooter, Shot shot, Location from, Vector direction, double range, boolean instant) {
        double seen = game.tick() + 1 - shot.rewind();
        game.distantBattle().shot(shot.faction(), from, shot.blaster().shotSound());
        if (shooter instanceof Player player) {
            game.analytics().playerShot(player);
        }
        if (instant) {
            step(new Bolt(shooter, shot, from.clone(), direction.clone(), range, null, seen));
            return;
        }
        var look = game.effects().config().bolt();
        var shown = from.clone().add(direction.clone().multiply(VISUAL_LEAD)).setDirection(direction);
        var display = Displays.item(shown, boltItem(shot.faction()), spawned -> {
            spawned.setBrightness(Displays.LIT);
            spawned.setTeleportDuration(1);
            spawned.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(look.width(), look.width(), look.length()), new Quaternionf().rotationY((float) Math.PI)));
            if (shot.drawn() && shooter instanceof Player player) {
                player.hideEntity(game.plugin(), spawned);
            }
        });
        flying.add(new Bolt(shooter, shot, from.clone(), direction.clone(), range, display, seen));
        if (!shot.drawn() && shooter instanceof Player player) {
            game.effects().ownBolt(player, shown, shot.faction());
        }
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
        trail(bolt, travelled);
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
            launch(victim, shot, at.clone().add(back.clone().multiply(PARRY_CLEARANCE)), back, game.config().stats(shot.blaster()).range());
            game.deflected(player, at);
            return;
        }
        boolean head = game.speeders().faction(victim).isEmpty() && at.getY() >= hit.eyeY() - HEAD_BELOW_EYES;
        impact(bolt, at);
        game.boltHit(bolt.shooter, bolt.shot.blaster(), victim, damage * (head ? bolt.shot.headshot() : 1),
                head && bolt.shot.headshot() > 1, bolt.direction);
    }

    /** Tells the shooter's mod how far along its line a bolt it drew stopped, {@code travelled} into this tick's move. */
    private void stopped(Bolt bolt, double travelled) {
        if (bolt.shooter instanceof Player player && bolt.shot.sequence().isPresent()) {
            game.link().stopped(player, bolt.shot.sequence().getAsInt(), bolt.range - bolt.left + travelled);
        }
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

    /**
     * Dots along what the bolt covered this tick. From behind the bolt its dots line up on the crosshair, where the
     * nearest would draw large enough to hide what it aims at, so its shooter gets smaller glowing ones, and only from
     * where its model first showed. Nobody else gets a dot within {@link #CLEAR_OF_EYES} blocks of their eyes, such as
     * a bolt passing them. Only every few of their dots goes past {@link #UNFORCED_RANGE}, so a far player gets a sparse
     * line and a near one a dense line.
     */
    private void trail(Bolt bolt, double length) {
        var look = game.effects().config().bolt();
        boolean hitscan = bolt.display == null;
        if (hitscan && length > TRAIL_CLEAR_OF_EYES) {
            var end = bolt.position.clone().add(bolt.direction.clone().multiply(length));
            game.effects().tracer(bolt.shooter, bolt.direction, boltItem(bolt.shot.faction()), MODEL_LENGTH, end,
                    bolt.shot.drawn());
        }
        double step = hitscan ? look.trailStep() * 2 : look.trailStep();
        var dust = new Particle.DustOptions(bolt.shot.faction().bolt(), look.trailSize());
        var viewers = bolt.position.getWorld().getPlayers().stream().filter(viewer -> !viewer.equals(bolt.shooter))
                .map(viewer -> new Viewer(viewer, viewer.getEyeLocation())).toList();
        var own = bolt.shooter instanceof Player shooter && !hitscan && !bolt.shot.drawn() ? Optional.of(shooter) : Optional.<Player>empty();
        var glow = own.map(shooter -> new Particle.DustTransition(Color.WHITE, bolt.shot.faction().bolt(), look.ownTrailSize()));
        double flown = bolt.range - bolt.left;
        double along = bolt.nextDot;
        for (; along < length; along += step) {
            var point = bolt.position.clone().add(bolt.direction.clone().multiply(along));
            boolean far = bolt.dots++ % look.farEvery() == 0;
            for (var viewer : viewers) {
                double distance = viewer.eye().distanceSquared(point);
                if (distance > CLEAR_OF_EYES * CLEAR_OF_EYES && (far || distance < UNFORCED_RANGE * UNFORCED_RANGE)) {
                    viewer.player().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust, far);
                }
            }
            if (own.isPresent() && flown + along >= VISUAL_LEAD) {
                own.get().spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0, 0, 0, 0, glow.get(), true);
            }
        }
        bolt.nextDot = along - length;
    }

    private record Viewer(Player player, Location eye) { }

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

    public void clear() {
        flying.forEach(bolt -> bolt.display.remove());
        flying.clear();
        lag.clear();
    }
}
