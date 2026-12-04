package me.blockcraft.zombies.game.boss;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Plays one boss's moves: through the wind-up it turns after its target at the move's rate and shows the zone with a
 * rising sound and the rig's clip; then each shape strikes and runs its active part. It also keeps the boss's grip on
 * a seized fighter, which may last from one move of a string into the next.
 */
final class Attack {

    /** Where a swing stands after a tick. */
    enum Beat { WINDUP, FEINT, ACTIVE, WALLED, RELEASED, RECOVERING, DONE }

    /**
     * Its hold on {@code victim} from {@code since}, which hurts them each second until {@code until}. A {@code solo}
     * victim has nobody to free them, so the grip never carries them into another link.
     */
    private static final class Grip {
        final Player victim;
        final Move move;
        final Move.Shape.Grab shape;
        final int since;
        final int until;
        final boolean solo;
        double freed;

        Grip(Player victim, Move move, Move.Shape.Grab shape, int since, int until, boolean solo) {
            this.victim = victim;
            this.move = move;
            this.shape = shape;
            this.since = since;
            this.until = until;
            this.solo = solo;
        }
    }

    private static final int SOUND_TICKS = 4;
    private static final int PULSE_TICKS = 20;
    /** How far in front of the boss's own body a held fighter dangles. */
    private static final double HOLD_GAP = 0.5;
    private static final double LUNGE_WIDTH = 0.6;
    private static final double TOSS_MARK = 1.5;
    private static final double TOSS_LIFT = 0.55;
    /** A thrown fighter is not taken as landed before this many ticks, while they still leave the ground. */
    private static final int TOSS_GRACE = 4;
    private static final double MAX_CLIP_SPEED = 3;
    /** How many recent ticks of a fighter's height count when a low blow passes, to forgive the client's delay. */
    private static final int JUMP_SAMPLES = 2;
    /** How far below a fighter's feet the floor is looked for; any farther and they are in the air. */
    private static final double FLOOR_DEPTH = 3;
    private static final double FLOOR_INSET = 0.05;
    /** A dodge is a dart: reads.dodge blocks sideways within this many ticks, more than walking or sprinting covers. */
    private static final int DODGE_TICKS = 6;
    private static final double[] SHINS_AND_SHOULDERS = {0.3, 1.2};
    /** Where the boss may come down around a spot: within this many blocks, from the nearest outwards. */
    private static final List<Vector> AROUND = around(4);
    private static final int[] RISES = {0, 1, -1, -2, -3};
    private static final int CRACK_LINES = 8;
    private static final double CRACK_FROM = 1.5;
    private static final int RUMBLE_TICKS = 3;

    private final BossHost host;
    private final Mob mob;
    private final BossSpec spec;
    private final Hits hits;
    private final Missiles missiles;
    private final Telegraph telegraph;
    private final Motion motion;
    private Grip grip;
    private Optional<String> looping = Optional.empty();
    private Optional<Location> addsFrom = Optional.empty();

    Attack(BossHost host, Mob mob, BossSpec spec, Hits hits, Missiles missiles, Telegraph telegraph, Motion motion) {
        this.host = host;
        this.mob = mob;
        this.spec = spec;
        this.hits = hits;
        this.missiles = missiles;
        this.telegraph = telegraph;
        this.motion = motion;
    }

    /** Where a roar's adds come from instead of the windows. */
    void addsFrom(Location at) {
        addsFrom = Optional.of(at.clone());
    }

    /**
     * Starts {@code move} with a wind-up of {@code windup} ticks, {@code shortest} being the least it could have rolled,
     * at {@code target}, or at the fixed {@code aim}, which it faces at once. The wind-up's clip starts so its key moment
     * meets the strike.
     */
    Swing begin(Move move, int tick, int windup, int shortest, Optional<Player> target, Optional<Vector> aim) {
        var here = mob.getLocation();
        var goal = aim.or(() -> target.filter(player -> player.getWorld().equals(here.getWorld())).map(player -> player.getLocation().toVector()))
                .orElseGet(here::toVector);
        int lead = move.clips().lead();
        boolean fits = lead <= windup;
        var toward = goal.clone().subtract(here.toVector()).setY(0);
        float yaw = aim.isPresent() && toward.lengthSquared() > 0 ? Geometry.yaw(toward) : mob.getBodyYaw();
        var swing = new Swing(move, tick, windup, Math.min(shortest, windup), target, aim.isPresent(), goal, yaw,
                fits ? tick + windup - lead : tick, fits ? 1 : Math.min(MAX_CLIP_SPEED, lead / (double) windup));
        mob.setAware(false);
        mob.getPathfinder().stopPathfinding();
        stopLoop();
        move.clips().hold().ifPresent(clip -> loop(clip, move.clips().holdLerp()));
        if (move.shape() instanceof Move.Shape.Shockwave wave) {
            wave.roar().ifPresent(sound -> mob.getWorld().playSound(here, sound, SoundCategory.HOSTILE, 3, 0.7f));
        }
        if (swing.clipAt == tick) {
            windupClip(swing);
        }
        return swing;
    }

    /** {@code fighters} are those in its room, the only ones its moves reach. */
    Beat run(Swing swing, int tick, int phase, List<Player> fighters) {
        if (swing.recovering()) {
            return tick >= swing.endAt ? Beat.DONE : Beat.RECOVERING;
        }
        if (tick < swing.strikeAt) {
            if (swing.move.feint().filter(feint -> tick == swing.start + feint.atTicks()).isPresent()) {
                return Beat.FEINT;
            }
            windup(swing, tick, fighters);
            return Beat.WINDUP;
        }
        if (tick == swing.strikeAt) {
            strike(swing, tick, phase, fighters);
        }
        if (tick < swing.activeEnd && mob.isValid() && act(swing, tick, phase, fighters)) {
            return Beat.WALLED;
        }
        return tick >= swing.activeEnd ? Beat.RELEASED : Beat.ACTIVE;
    }

    /** Its recovery begins: a fighter still held is thrown off. */
    void recover(Swing swing, int tick) {
        swing.endAt = tick + swing.move.timing().recoverTicks();
        stopLoop();
        release(swing);
    }

    /** Lets go of a held fighter at the end of {@code swing}, throwing them along its facing. */
    void release(Swing swing) {
        if (grip != null) {
            letGo(swing.direction.clone().multiply(swing.move.knockback()).setY(0.6));
        }
    }

    /** Stops whatever runs: its looping clip and its grip. */
    void cancel() {
        stopLoop();
        if (grip != null) {
            letGo(new Vector(0, 0.2, 0));
        }
    }

    /** Whether its grip may carry into the next link: it holds someone a teammate could still free. */
    boolean carries() {
        return grip != null && !grip.solo;
    }

    boolean holds(Player player) {
        return grip != null && grip.victim.equals(player);
    }

    /**
     * A teammate's hit worth {@code share} of the boss's health pries at its grip; the grabbing move once it lets go,
     * telling the one held who freed them.
     */
    Optional<Move> free(Player shooter, double share) {
        if (grip == null || grip.victim.equals(shooter)) {
            return Optional.empty();
        }
        grip.freed += share;
        if (grip.freed < grip.shape.freeShare()) {
            return Optional.empty();
        }
        var move = grip.move;
        host.feedback(grip.victim, host.messages().get("boss.grab.freed", Placeholder.unparsed("player", shooter.getName())));
        letGo(new Vector(0, 0.2, 0));
        return Optional.of(move);
    }

    /**
     * Keeps a seized fighter dangling in front of it until it lets go or they fall, hurting them each second while the
     * grab lasts but not while they wait for a throw.
     */
    void hold(int tick) {
        if (grip == null) {
            return;
        }
        var victim = grip.victim;
        if (!host.fighting(victim) || !victim.getWorld().equals(mob.getWorld())) {
            grip = null;
            return;
        }
        var spot = mob.getLocation().add(Geometry.facing(mob.getBodyYaw()).multiply(mob.getWidth() / 2 + HOLD_GAP));
        var at = victim.getLocation();
        if (host.open(spot) && spot.getBlock().isPassable() && spot.clone().add(0, 1, 0).getBlock().isPassable()
                && at.distanceSquared(spot) > 0.25) {
            spot.setYaw(at.getYaw());
            spot.setPitch(at.getPitch());
            victim.teleport(spot);
        }
        victim.setVelocity(new Vector(0, Math.min(0, victim.getVelocity().getY()), 0));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 6, false, false));
        if ((tick - grip.since) % PULSE_TICKS == 0) {
            host.status(victim, host.messages().get("boss.grab.held"));
            if (tick > grip.since && tick < grip.until) {
                hits.hurt(victim, grip.shape.holdDamage());
            }
        }
    }

    /** Turns towards {@code target} by at most {@code step} degrees, as between the links of a string. */
    void turnTowards(Optional<Player> target, double step) {
        var here = mob.getLocation();
        target.filter(player -> player.getWorld().equals(here.getWorld())).ifPresent(player -> {
            var toward = player.getLocation().toVector().subtract(here.toVector()).setY(0);
            if (toward.lengthSquared() > 0) {
                face(Geometry.turn(mob.getBodyYaw(), Geometry.yaw(toward), step));
            }
        });
    }

    private void windup(Swing swing, int tick, List<Player> fighters) {
        var here = mob.getLocation();
        if (tick < swing.strikeAt - swing.move.aim().lockTicks()) {
            track(swing, here, swing.move.aim().turn(), swing.move.aim().leadTicks());
        }
        face(swing.yaw);
        if (!swing.dodged && !swing.fixed) {
            swing.target.filter(host::fighting).ifPresent(player -> swing.dodged = dodges(player, swing, tick));
        }
        if (tick == swing.clipAt && tick > swing.start) {
            windupClip(swing);
        }
        int elapsed = tick - swing.start;
        double fill = Telegraph.fill(elapsed, swing.shortest, swing.strikeAt - swing.start);
        if (elapsed % SOUND_TICKS == 0) {
            mob.getWorld().playSound(here, swing.move.sound().orElse(spec.style().windupSound()), SoundCategory.HOSTILE, 1.3f,
                    (float) (0.5 + 1.3 * fill));
        }
        if (elapsed % 2 == 0) {
            draw(swing, here.toVector(), fill, fighters);
        }
    }

    /**
     * Whether {@code player} dodges the wind-up: darts sideways to its facing within a few ticks of it, which walking
     * never does, or sprint-jumps.
     */
    private boolean dodges(Player player, Swing swing, int tick) {
        var moved = motion.moved(player.getUniqueId(), Math.min(DODGE_TICKS, tick - swing.start));
        return Geometry.sideways(moved, Geometry.facing(swing.yaw)) >= spec.reads().dodge()
                || player.isSprinting() && jumped(player, Geometry.JUMPED);
    }

    /** Turns the swing after where its target will stand {@code lead} ticks on, or after its fixed aim. */
    private void track(Swing swing, Location here, double turn, int lead) {
        if (!swing.fixed) {
            swing.target.filter(host::fighting).filter(player -> player.getWorld().equals(here.getWorld()))
                    .ifPresent(player -> swing.aim = motion.lead(player.getUniqueId(), player.getLocation().toVector(), lead));
        }
        var toward = swing.aim.clone().subtract(here.toVector()).setY(0);
        if (toward.lengthSquared() > 0) {
            swing.yaw = Geometry.turn(swing.yaw, Geometry.yaw(toward), turn);
        }
    }

    private void draw(Swing swing, Vector origin, double fill, List<Player> fighters) {
        var world = mob.getWorld();
        var facing = Geometry.facing(swing.yaw);
        switch (swing.move.shape()) {
            case Move.Shape.Slam slam -> telegraph.circle(world, origin.clone().add(facing.multiply(slam.offset())), slam.radius(), fill);
            case Move.Shape.Sweep sweep -> telegraph.cone(world, origin, facing, sweep.angle(), sweep.range(), fill);
            case Move.Shape.Charge charge -> telegraph.lane(world, origin, facing,
                    lane(origin, facing, charge.speed() * swing.move.timing().activeTicks()), charge.width(), fill);
            case Move.Shape.Leap leap -> telegraph.circle(world, landing(swing), leap.radius(), fill);
            case Move.Shape.Shockwave wave -> {
                telegraph.ring(world, origin, wave.radius());
                telegraph.closing(world, origin, wave.radius() * (1 - fill));
                if (wave.roar().isPresent()) {
                    cracks(swing, origin, wave.radius() * fill);
                }
            }
            case Move.Shape.Grab grab -> {
                double lunge = lane(origin, facing, grab.lunge());
                if (lunge > 0) {
                    telegraph.lane(world, origin, facing, lunge, LUNGE_WIDTH, fill);
                }
                telegraph.cone(world, origin.clone().add(facing.clone().multiply(lunge)), facing, grab.angle(), grab.range(), fill);
            }
            case Move.Shape.Toss toss -> telegraph.circle(world, origin.clone().add(facing.multiply(toss.distance())), TOSS_MARK, fill);
            case Move.Shape.Projectile projectile -> {
                telegraph.circle(world, swing.aim, projectile.radius(), fill);
                world.spawnParticle(spec.style().particle(), hand(facing), 1 + (int) (fill * 6), 0.15, 0.15, 0.15, 0.01);
            }
            case Move.Shape.Roar roar -> telegraph.circle(world, origin, roar.radius(), fill);
            case Move.Shape.Flare flare -> {
                telegraph.band(world, origin, flare.safe(), flare.radius(), fill);
                world.spawnParticle(Particle.FLAME, core(), 1 + (int) (fill * 8), 0.3, 0.3, 0.3, 0.02);
            }
            case Move.Shape.Debris debris -> {
                for (var fighter : buried(debris, fighters)) {
                    telegraph.circle(world, fighter.getLocation().toVector(), debris.radius() + debris.spread(), 0);
                }
            }
        }
    }

    private void strike(Swing swing, int tick, int phase, List<Player> fighters) {
        var here = mob.getLocation();
        swing.origin = here.toVector();
        swing.direction = Geometry.facing(swing.yaw);
        swing.startedOpen = host.open(here);
        swing.move.clips().active().ifPresent(clip -> loop(clip, 0));
        switch (swing.move.shape()) {
            case Move.Shape.Slam slam -> {
                var center = swing.origin.clone().add(swing.direction.clone().multiply(slam.offset()));
                hits.impact(center, slam.radius());
                hits.circle(swing, center, slam.radius(), fighters);
                missiles.hazard(swing.move, center, phase, tick);
            }
            case Move.Shape.Sweep sweep -> {
                hits.sound(here);
                swing.blade = -sweep.angle();
                if (swing.move.timing().activeTicks() == 0) {
                    blade(swing, sweep, swing.yaw - sweep.angle(), swing.yaw + sweep.angle(), fighters);
                }
            }
            case Move.Shape.Charge ignored -> hits.sound(here);
            case Move.Shape.Leap ignored -> {
                swing.aim = landing(swing);
                mob.getWorld().spawnParticle(Particle.CLOUD, here, 12, 0.5, 0.1, 0.5, 0.05);
            }
            case Move.Shape.Shockwave wave -> hits.impact(swing.origin, wave.roar().isPresent() ? 3 : 1.5);
            case Move.Shape.Grab grab -> {
                hits.sound(here);
                if (swing.move.timing().activeTicks() == 0) {
                    seize(swing, grab, tick, fighters);
                }
            }
            case Move.Shape.Toss toss -> hurl(swing, toss, tick);
            case Move.Shape.Projectile projectile -> missiles.lob(swing.move, projectile, hand(swing.direction), swing.aim, phase);
            case Move.Shape.Roar roar -> roar(swing, roar, fighters);
            case Move.Shape.Flare flare -> {
                var world = mob.getWorld();
                world.spawnParticle(Particle.FLASH, core(), 1, 0, 0, 0, 0, spec.style().fill());
                world.spawnParticle(Particle.FLAME, core(), 60, 1, 1, 1, 0.25);
                hits.impact(swing.origin, flare.safe());
                for (var fighter : fighters) {
                    var feet = fighter.getLocation().toVector();
                    if (Geometry.inFlare(swing.origin, flare.safe(), flare.radius(), feet)) {
                        hits.once(swing, fighter, feet.subtract(swing.origin));
                    }
                }
            }
            case Move.Shape.Debris debris -> {
                var buried = buried(debris, fighters);
                if (buried.isEmpty()) {
                    swing.activeEnd = tick;
                    return;
                }
                hits.impact(swing.origin, 2);
                var random = ThreadLocalRandom.current();
                for (var fighter : buried) {
                    var feet = fighter.getLocation().toVector();
                    double turn = random.nextDouble(2 * Math.PI);
                    for (int piece = 0; piece < debris.pieces(); piece++) {
                        double angle = turn + 2 * Math.PI * piece / debris.pieces();
                        var center = feet.clone().add(new Vector(Math.cos(angle), 0, Math.sin(angle)).multiply(debris.spread()));
                        missiles.drop(swing, debris, center, tick, swing.activeEnd);
                    }
                }
            }
        }
    }

    /** One tick of the active part; whether a charge ran into a wall. */
    private boolean act(Swing swing, int tick, int phase, List<Player> fighters) {
        switch (swing.move.shape()) {
            case Move.Shape.Charge charge -> {
                return charge(swing, charge, tick, fighters);
            }
            case Move.Shape.Leap leap -> leap(swing, leap, tick, phase, fighters);
            case Move.Shape.Shockwave wave -> shockwave(swing, wave, tick, fighters);
            case Move.Shape.Grab grab -> lunge(swing, grab, tick, fighters);
            case Move.Shape.Sweep sweep -> sweep(swing, sweep, tick, fighters);
            case Move.Shape.Toss ignored -> land(swing, tick);
            case Move.Shape.Flare ignored -> mob.getWorld().spawnParticle(Particle.FLAME, core(), 6, 0.5, 0.5, 0.5, 0.05);
            case Move.Shape.Slam ignored -> { }
            case Move.Shape.Projectile ignored -> { }
            case Move.Shape.Roar ignored -> { }
            case Move.Shape.Debris ignored -> { }
        }
        return false;
    }

    /**
     * The blade crosses on from where it reached last tick, within the cone it showed, turning on after its target while
     * it does.
     */
    private void sweep(Swing swing, Move.Shape.Sweep sweep, int tick, List<Player> fighters) {
        if (swing.move.aim().activeTurn() > 0) {
            track(swing, mob.getLocation(), swing.move.aim().activeTurn(), 0);
            face(swing.yaw);
        }
        float struck = Geometry.yaw(swing.direction);
        double from = swing.blade;
        swing.blade = Geometry.blade(from, Geometry.wrap(swing.yaw - struck), sweep.angle(), tick - swing.strikeAt + 1,
                Math.max(1, swing.move.timing().activeTicks()));
        var edge = Geometry.facing((float) (struck + swing.blade));
        var world = mob.getWorld();
        for (double along = 1; along <= sweep.range(); along += 1.2) {
            world.spawnParticle(spec.style().particle(), swing.origin.getX() + edge.getX() * along, swing.origin.getY() + 0.6,
                    swing.origin.getZ() + edge.getZ() * along, 2, 0.1, 0.2, 0.1, 0.01);
        }
        blade(swing, sweep, struck + from, struck + swing.blade, fighters);
    }

    private void blade(Swing swing, Move.Shape.Sweep sweep, double from, double to, List<Player> fighters) {
        for (var fighter : fighters) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.inSector(swing.origin, from, to, sweep.range(), feet) && (sweep.clearance() == 0 || !jumped(fighter, sweep.clearance()))) {
                hits.once(swing, fighter, feet.subtract(swing.origin));
            }
        }
    }

    /** Whether {@code fighter}'s feet were lately more than {@code clearance} over the floor beneath them, not the boss's. */
    private boolean jumped(Player fighter, double clearance) {
        return Geometry.jumped(motion.highest(fighter.getUniqueId(), JUMP_SAMPLES, fighter.getLocation().getY()), floor(fighter), clearance);
    }

    /** The top of the floor beneath any corner of {@code fighter}'s feet, or {@link #FLOOR_DEPTH} below them over a drop. */
    private static double floor(Player fighter) {
        var box = fighter.getBoundingBox();
        var world = fighter.getWorld();
        double floor = box.getMinY() - FLOOR_DEPTH;
        for (double x : new double[] {box.getMinX() + FLOOR_INSET, box.getMaxX() - FLOOR_INSET}) {
            for (double z : new double[] {box.getMinZ() + FLOOR_INSET, box.getMaxZ() - FLOOR_INSET}) {
                var hit = world.rayTraceBlocks(new Location(world, x, box.getMinY() + FLOOR_INSET, z), new Vector(0, -1, 0),
                        FLOOR_DEPTH + FLOOR_INSET, FluidCollisionMode.NEVER, true);
                if (hit != null) {
                    floor = Math.max(floor, hit.getHitPosition().getY());
                }
            }
        }
        return floor;
    }

    private boolean charge(Swing swing, Move.Shape.Charge charge, int tick, List<Player> fighters) {
        var at = mob.getLocation();
        var step = swing.direction.clone().multiply(charge.speed());
        var next = at.clone().add(step);
        if (blocked(at, swing.direction, charge.speed() + 0.4) || walled(step) || swing.startedOpen && !host.open(next)) {
            mob.getWorld().spawnParticle(Particle.EXPLOSION, at.clone().add(swing.direction).add(0, 1, 0), 1);
            hits.sound(at);
            return true;
        }
        next.setDirection(swing.direction);
        mob.teleport(next);
        mob.getWorld().spawnParticle(spec.style().particle(), next.getX(), next.getY() + 0.3, next.getZ(), 4, 0.3, 0.1, 0.3, 0.01);
        if ((tick - swing.strikeAt) % SOUND_TICKS == 0) {
            mob.getWorld().playSound(next, "minecraft:entity.ravager.step", SoundCategory.HOSTILE, 1.2f, 0.8f);
        }
        for (var fighter : fighters) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.inLane(at.toVector(), swing.direction, charge.speed(), charge.width(), feet)) {
                var side = new Vector(swing.direction.getZ(), 0, -swing.direction.getX());
                if (side.dot(feet.clone().subtract(at.toVector())) < 0) {
                    side.multiply(-1);
                }
                hits.once(swing, fighter, side.add(swing.direction.clone().multiply(0.4)));
            }
        }
        return false;
    }

    private void leap(Swing swing, Move.Shape.Leap leap, int tick, int phase, List<Player> fighters) {
        int flight = tick - swing.strikeAt + 1;
        int ticks = swing.activeEnd - swing.strikeAt;
        var position = Geometry.arc(swing.origin, swing.aim, leap.height(), flight / (double) ticks);
        mob.teleport(position.toLocation(mob.getWorld(), swing.yaw, 0));
        mob.setVelocity(new Vector());
        if (flight % 2 == 0) {
            telegraph.circle(mob.getWorld(), swing.aim, leap.radius(), 1);
        }
        if (flight == ticks) {
            hits.impact(swing.aim, leap.radius());
            hits.circle(swing, swing.aim, leap.radius(), fighters);
            missiles.hazard(swing.move, swing.aim, phase, tick);
        }
    }

    /**
     * The ring runs out across the floor, drawn ahead of where it strikes by {@link Geometry#WAVE_LAG} ticks; each fighter
     * it has yet to reach hears it rumble towards them from where it is.
     */
    private void shockwave(Swing swing, Move.Shape.Shockwave wave, int tick, List<Player> fighters) {
        int ticks = swing.activeEnd - swing.strikeAt;
        int step = tick - swing.strikeAt + 1;
        double drawn = Geometry.waveDrawn(wave.radius(), ticks, step);
        double struck = Geometry.waveStruck(wave.radius(), ticks, step);
        double width = Geometry.waveBand(wave.radius(), ticks);
        var world = mob.getWorld();
        var origin = swing.origin;
        telegraph.wave(world, origin, drawn);
        int points = Math.clamp((int) Math.ceil(2 * Math.PI * drawn / 2), 8, 64);
        for (int point = 0; point < points; point++) {
            double angle = 2 * Math.PI * point / points;
            world.spawnParticle(spec.style().particle(), origin.getX() + Math.cos(angle) * drawn, origin.getY() + 0.3,
                    origin.getZ() + Math.sin(angle) * drawn, 1, 0, 0.05, 0, 0.005);
        }
        for (var fighter : fighters) {
            var feet = fighter.getLocation().toVector();
            var away = feet.clone().subtract(origin).setY(0);
            if (step % RUMBLE_TICKS == 0 && away.length() > drawn && away.lengthSquared() > 0) {
                var front = origin.clone().add(away.normalize().multiply(drawn));
                fighter.playSound(front.toLocation(world), "minecraft:block.deepslate.break", SoundCategory.HOSTILE, 1.2f, 0.5f);
            }
            if (Geometry.onRing(origin, struck, width, feet) && !jumped(fighter, Geometry.JUMPED)) {
                hits.once(swing, fighter, feet.subtract(origin));
            }
        }
    }

    /** Cracks run out from where it stands to {@code reach} as its quake winds up, turned anew for every swing. */
    private void cracks(Swing swing, Vector origin, double reach) {
        double turn = swing.start * 0.618 % 1;
        for (int line = 0; line < CRACK_LINES; line++) {
            Telegraph.crack(mob.getWorld(), origin, 2 * Math.PI * (line + turn) / CRACK_LINES, CRACK_FROM, reach, 2);
        }
    }

    /** Lunges on through the active part and seizes as it ends; with a fighter held it stays active until it lets go. */
    private void lunge(Swing swing, Move.Shape.Grab grab, int tick, List<Player> fighters) {
        int lungeEnd = swing.strikeAt + swing.move.timing().activeTicks();
        if (tick >= lungeEnd) {
            if (grip == null) {
                swing.activeEnd = tick;
            }
            return;
        }
        var at = mob.getLocation();
        double speed = grab.lunge() / swing.move.timing().activeTicks();
        var step = swing.direction.clone().multiply(speed);
        if (speed > 0 && !blocked(at, swing.direction, speed + 0.4) && !walled(step) && (!swing.startedOpen || host.open(at.clone().add(step)))) {
            var next = at.clone().add(step);
            next.setDirection(swing.direction);
            mob.teleport(next);
        }
        if (tick == lungeEnd - 1) {
            seize(swing, grab, tick, fighters);
        }
    }

    /** Seizes the nearest fighter in its claw's reach that it can see, never one behind a wall. */
    private void seize(Swing swing, Move.Shape.Grab grab, int tick, List<Player> fighters) {
        var here = mob.getLocation().toVector();
        var caught = fighters.stream().filter(host::fighting)
                .filter(fighter -> Geometry.inCone(here, swing.direction, grab.angle(), grab.range(), fighter.getLocation().toVector()))
                .filter(mob::hasLineOfSight)
                .min(Comparator.comparingDouble(fighter -> fighter.getLocation().toVector().distanceSquared(here)));
        mob.getWorld().playSound(mob.getLocation(), "minecraft:entity.evoker_fangs.attack", SoundCategory.HOSTILE, 1.4f, 0.6f);
        if (caught.isEmpty()) {
            swing.activeEnd = tick + 1;
            return;
        }
        var victim = caught.get();
        boolean solo = host.fighters().size() == 1;
        swing.activeEnd = tick + 1 + (solo ? grab.soloHoldTicks() : grab.holdTicks());
        grip = new Grip(victim, swing.move, grab, tick, swing.activeEnd, solo);
        swing.struck.add(victim.getUniqueId());
        host.broadcast("boss.grab.caught", Placeholder.unparsed("player", victim.getName()));
        hits.hurt(victim, swing.move.damage());
    }

    /** Hurls the fighter in its grip ahead, to land the toss's distance away. */
    private void hurl(Swing swing, Move.Shape.Toss toss, int tick) {
        if (grip == null) {
            swing.activeEnd = tick;
            return;
        }
        var victim = grip.victim;
        grip = null;
        swing.thrown = victim;
        swing.thrownAt = tick;
        victim.setVelocity(swing.direction.clone().multiply(Geometry.hurl(toss.distance(), TOSS_LIFT)).setY(TOSS_LIFT));
        hits.sound(mob.getLocation());
    }

    /** The thrown fighter takes the toss's damage as they land, or as the active part ends if they never seem to. */
    private void land(Swing swing, int tick) {
        var thrown = swing.thrown;
        if (thrown == null || swing.landed) {
            return;
        }
        boolean grounded = tick - swing.thrownAt >= TOSS_GRACE
                && !thrown.getLocation().subtract(0, 0.2, 0).getBlock().isPassable();
        if (grounded || tick == swing.activeEnd - 1) {
            swing.landed = true;
            if (host.fighting(thrown)) {
                hits.hurt(thrown, swing.move.damage());
                thrown.getWorld().spawnParticle(Particle.BLOCK, thrown.getLocation(), 20, 0.4, 0.1, 0.4,
                        thrown.getLocation().subtract(0, 0.5, 0).getBlock().getBlockData());
            }
            swing.activeEnd = tick;
        }
    }

    private void roar(Swing swing, Move.Shape.Roar roar, List<Player> fighters) {
        var here = mob.getLocation();
        hits.impact(swing.origin, roar.radius());
        hits.circle(swing, swing.origin, roar.radius(), fighters);
        if (!mob.isValid()) {
            return;
        }
        roar.adds().forEach((kind, count) -> addsFrom.ifPresentOrElse(at -> host.summonAt(kind, count, at), () -> host.summon(kind, count, here)));
        if (roar.heal() > 0) {
            host.fighters().forEach(fighter -> host.heal(fighter, roar.heal()));
        }
    }

    /** The fighters in its room that debris falls on: those off its floor or far from it. */
    private List<Player> buried(Move.Shape.Debris debris, List<Player> fighters) {
        var here = mob.getLocation();
        return fighters.stream().filter(fighter -> Math.abs(fighter.getLocation().getY() - here.getY()) >= Geometry.REACH
                || Geometry.flat(fighter.getLocation().toVector(), here.toVector()) >= debris.beyond()).toList();
    }

    private void windupClip(Swing swing) {
        swing.move.clips().windup().ifPresent(clip -> {
            stopLoop();
            host.play(mob, clip, swing.clipSpeed);
        });
    }

    private void loop(String clip, int lerp) {
        stopLoop();
        host.loop(mob, clip, lerp);
        looping = Optional.of(clip);
    }

    private void stopLoop() {
        looping.ifPresent(clip -> host.stop(mob, clip));
        looping = Optional.empty();
    }

    private void letGo(Vector velocity) {
        var victim = grip.victim;
        grip = null;
        if (host.fighting(victim)) {
            victim.setVelocity(velocity);
        }
    }

    private void face(float yaw) {
        mob.setRotation(yaw, 0);
        mob.setBodyYaw(yaw);
    }

    /** Where the swing's leap lands, found again only when its aim moves to another block; where it stands if nowhere. */
    private Vector landing(Swing swing) {
        var key = swing.aim.toBlockVector();
        if (!key.equals(swing.landingFor)) {
            swing.landingFor = key;
            swing.landing = land(swing.aim, swing.move).orElseGet(() -> mob.getLocation().toVector());
        }
        return swing.landing.clone();
    }

    /** The open floor nearest {@code aim}, or nearest as far towards it as the leap reaches, that the boss fits on. */
    Optional<Vector> land(Vector aim, Move leap) {
        var from = mob.getLocation().toVector();
        var offset = aim.clone().subtract(from);
        double limit = leap.pick().maxRange() * 1.25;
        var goal = offset.length() <= limit ? aim : from.add(offset.normalize().multiply(limit));
        return nearestFit(goal);
    }

    /**
     * The spot within a few blocks of {@code around}, nearest first, where the boss stands on floor that fighters may
     * enter, its body clear of every wall and ceiling.
     */
    Optional<Vector> nearestFit(Vector around) {
        var world = mob.getWorld();
        double half = mob.getWidth() / 2;
        double height = mob.getHeight();
        for (var offset : AROUND) {
            for (int rise : RISES) {
                var feet = around.clone().add(offset).add(new Vector(0, rise, 0));
                var body = new BoundingBox(feet.getX() - half, feet.getY() + 0.01, feet.getZ() - half, feet.getX() + half, feet.getY() + height, feet.getZ() + half);
                if (!world.getBlockAt(feet.getBlockX(), (int) Math.floor(feet.getY() - 0.01), feet.getBlockZ()).isPassable()
                        && !world.hasCollisionsIn(body) && host.open(feet.toLocation(world).add(0, 0.5, 0))) {
                    return Optional.of(feet);
                }
            }
        }
        return Optional.empty();
    }

    private static List<Vector> around(int radius) {
        var offsets = new ArrayList<Vector>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= radius * radius) {
                    offsets.add(new Vector(x, 0, z));
                }
            }
        }
        offsets.sort(Comparator.comparingDouble(Vector::lengthSquared));
        return List.copyOf(offsets);
    }

    /** How far a run from {@code origin} goes before the first wall, up to {@code length}. */
    double lane(Vector origin, Vector direction, double length) {
        if (length <= 0) {
            return 0;
        }
        var world = mob.getWorld();
        var hit = world.rayTraceBlocks(origin.toLocation(world).add(0, SHINS_AND_SHOULDERS[0], 0), direction, length, FluidCollisionMode.NEVER, true);
        return hit == null ? length : hit.getHitPosition().setY(origin.getY()).distance(origin);
    }

    private Location hand(Vector facing) {
        return mob.getLocation().add(facing.clone().multiply(0.8)).add(0, host.height(mob) * 0.75, 0);
    }

    private Location core() {
        return mob.getLocation().add(0, host.height(mob) * 0.6, 0);
    }

    /** Whether its body, above its shins, would meet a wall or a ceiling one {@code step} on. */
    private boolean walled(Vector step) {
        var body = mob.getBoundingBox().shift(step);
        return mob.getWorld().hasCollisionsIn(body.resize(body.getMinX(), body.getMinY() + SHINS_AND_SHOULDERS[0], body.getMinZ(),
                body.getMaxX(), body.getMaxY(), body.getMaxZ()));
    }

    /** Whether a wall stands within {@code distance} ahead at shin or shoulder height. */
    private static boolean blocked(Location at, Vector direction, double distance) {
        for (double height : SHINS_AND_SHOULDERS) {
            if (at.getWorld().rayTraceBlocks(at.clone().add(0, height, 0), direction, distance, FluidCollisionMode.NEVER, true) != null) {
                return true;
            }
        }
        return false;
    }
}
