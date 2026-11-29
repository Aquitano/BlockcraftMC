package me.blockcraft.zombies.game.boss;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BlockVector;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One boss's fight: between moves it chases as any enemy does; when ready it picks a move for its target, shows the
 * zone through the wind-up, strikes, and recovers with its back open. Damage breaks its posture into a stagger, and
 * falling health moves it into its next phase. Everything it put into the world goes with {@link #end}.
 */
public final class BossFight {

    /** Hears what happens in one fight, such as a quest that waits for its boss to fall. */
    public interface Listener {

        Listener NONE = new Listener() { };

        default void phase(int phase) { }

        default void defeated() { }
    }

    private enum State { CHASE, MOVE, STAGGER }

    private static final int PICK_TICKS = 5;
    private static final int BAR_TICKS = 5;
    private static final int PULSE_TICKS = 20;
    private static final int SOUND_TICKS = 4;
    /** The share of a wind-up after which the boss stops turning after its target, so a sidestep still dodges. */
    private static final double LOCK_SHARE = 0.6;
    private static final double RING_WIDTH = 0.6;
    private static final double ORB_RADIUS = 0.7;
    private static final double ORB_TOUCH = 1.1;
    private static final double BODY = 1;
    /** How far in front of the boss's own body a held fighter dangles. */
    private static final double HOLD_GAP = 0.5;
    private static final double[] SHINS_AND_SHOULDERS = {0.3, 1.2};
    /** Where the boss may come down around a spot: within this many blocks, from the nearest outwards. */
    private static final List<Vector> AROUND = around(4);
    private static final int[] RISES = {0, 1, -1, -2, -3};

    private static final class Swing {
        final Move move;
        final int start;
        final int strikeAt;
        final boolean chained;
        final Set<UUID> struck = new HashSet<>();
        Optional<Player> target;
        Vector aim;
        float yaw;
        Vector origin = new Vector();
        Vector direction = new Vector();
        int activeEnd;
        boolean startedOpen;
        Player victim;
        double freed;
        BlockVector landingFor;
        Vector landing;

        Swing(Move move, int start, int windup, boolean chained, Optional<Player> target, Vector aim, float yaw) {
            this.move = move;
            this.start = start;
            this.strikeAt = start + windup;
            this.activeEnd = strikeAt + move.activeTicks();
            this.chained = chained;
            this.target = target;
            this.aim = aim;
            this.yaw = yaw;
        }

        int endAt() {
            return activeEnd + move.recoverTicks();
        }
    }

    private static final class Orb {
        final ItemDisplay display;
        final Vector position;
        final Vector velocity;
        final Vector aim;
        final double distance;
        final Move move;
        final Move.Shape.Projectile shape;
        double travelled;

        Orb(ItemDisplay display, Vector position, Vector aim, Move move, Move.Shape.Projectile shape) {
            this.display = display;
            this.position = position;
            this.aim = aim;
            this.move = move;
            this.shape = shape;
            this.distance = aim.distance(position);
            this.velocity = distance == 0 ? new Vector() : aim.clone().subtract(position).multiply(shape.speed() / distance);
        }
    }

    private record Burning(Vector center, double radius, double damage, int until) { }

    private final BossHost host;
    private final Mob mob;
    private final String key;
    private final BossSpec spec;
    private final double fullHealth;
    private final double damage;
    private final BossBar bar;
    private final Telegraph telegraph;
    private final Posture posture;
    private final MovePicker picker = new MovePicker();
    private final Pursuit pursuit;
    private final List<Orb> orbs = new ArrayList<>();
    private final List<Burning> burning = new ArrayList<>();
    private Listener listener = Listener.NONE;
    private State state = State.CHASE;
    /** After a stagger the boss cannot be staggered again until its next attack lands, so focused fire cannot lock it. */
    private boolean steadied;
    private boolean opened;
    private Swing swing;
    private Optional<Move> forced = Optional.empty();
    private int phase = 1;
    private int readyAt;
    private int staggerUntil;
    private int exposedUntil;
    private int invulnerableUntil;

    /**
     * {@code key} names the boss's texts, {@code boss.<key>.phase-<n>.bar} above all; {@code fullHealth} is its health
     * in the points a hit deals and {@code damage} what a move with a damage share of 1 deals.
     */
    public BossFight(BossHost host, Mob mob, String key, BossSpec spec, double fullHealth, double damage, int tick) {
        this.host = host;
        this.mob = mob;
        this.key = key;
        this.spec = spec;
        this.fullHealth = fullHealth;
        this.damage = damage;
        this.telegraph = new Telegraph(spec.style());
        this.posture = new Posture(spec.posture());
        this.readyAt = tick + spec.gapTicks();
        this.pursuit = new Pursuit(spec.reachTicks(), tick);
        this.bar = BossBar.bossBar(host.messages().get(barKey()), 1, spec.phase(1).bar(), BossBar.Overlay.NOTCHED_10);
        Bukkit.getServer().showBossBar(bar);
    }

    public Mob mob() {
        return mob;
    }

    public String key() {
        return key;
    }

    public int phase() {
        return phase;
    }

    public int phases() {
        return spec.phases().size();
    }

    public Set<String> moves() {
        return spec.moves().keySet();
    }

    /** Plays {@code move} as soon as it may pick again, whatever its range and phase; whether it has that move. */
    public boolean force(String move) {
        var found = spec.moves().get(move);
        if (found == null) {
            return false;
        }
        forced = Optional.of(found);
        return true;
    }

    /**
     * Drops its health just below where {@code target} begins, so it enters that phase on its next tick; false for a
     * phase it has reached or lacks.
     */
    public boolean drop(int target) {
        var max = mob.getAttribute(Attribute.MAX_HEALTH);
        if (target <= phase || target > phases() || max == null || !mob.isValid()) {
            return false;
        }
        mob.setHealth(max.getValue() * Math.max(0.01, spec.phase(target).health() - 0.005));
        return true;
    }

    public void listen(Listener listener) {
        this.listener = listener;
    }

    /** Whether a move or a stagger holds it in place, so it neither walks nor bites. */
    public boolean busy() {
        return state != State.CHASE;
    }

    /** {@code engaged} once the boss is inside with fighters to go for; until then it only walks. */
    public void tick(int tick, boolean engaged) {
        if (!mob.isValid()) {
            return;
        }
        if (tick % BAR_TICKS == 0) {
            bar.progress((float) Math.clamp(healthShare(), 0, 1));
            Bukkit.getServer().showBossBar(bar);
        }
        for (var orb : List.copyOf(orbs)) {
            if (fly(orb, tick)) {
                orbs.remove(orb);
            }
        }
        for (var zone : List.copyOf(burning)) {
            if (smoulder(zone, tick)) {
                burning.remove(zone);
            }
        }
        if (!mob.isValid()) {
            return;
        }
        int reached = spec.phaseAt(healthShare());
        if (reached > phase) {
            enter(reached, tick);
        }
        switch (state) {
            case CHASE -> {
                if (engaged && !opened) {
                    opened = true;
                    spec.phase(1).roar().map(spec.moves()::get).ifPresent(roar -> begin(roar, Optional.empty(), tick, true));
                } else if (engaged && forced.isPresent()) {
                    var move = forced.get();
                    forced = Optional.empty();
                    begin(move, target(), tick, false);
                } else if (engaged && tick >= readyAt && tick % PICK_TICKS == 0) {
                    var target = target();
                    target.flatMap(player -> pick(player, false)).ifPresentOrElse(move -> begin(move, target, tick, false), () -> reach(tick));
                }
            }
            case MOVE -> run(swing, tick);
            case STAGGER -> {
                if (tick % 4 == 0) {
                    var head = mob.getLocation().add(0, height() + 0.3, 0);
                    mob.getWorld().spawnParticle(Particle.ENCHANTED_HIT, head, 4, 0.3, 0.1, 0.3, 0);
                }
                if (tick >= staggerUntil) {
                    chase(tick);
                }
            }
        }
        if (tick < exposedUntil && tick % 3 == 0) {
            var back = mob.getLocation().add(facing().multiply(-0.5)).add(0, height() * 0.6, 0);
            mob.getWorld().spawnParticle(Particle.GLOW, back, 3, 0.25, 0.3, 0.25, 0);
        }
    }

    /**
     * The damage a fighter's hit from {@code from} deals: none while it roars, more into its open back. The hit also
     * wears down its posture and pries loose a teammate in its grip.
     */
    public double shot(Player shooter, Vector from, double dealt, int tick) {
        if (tick < invulnerableUntil) {
            shooter.playSound(mob.getLocation(), "minecraft:item.shield.block", SoundCategory.HOSTILE, 0.8f, 0.8f);
            return 0;
        }
        double damage = dealt;
        if (tick < exposedUntil && Geometry.behind(facing(), from.clone().subtract(mob.getLocation().toVector()), spec.weakAngle())) {
            damage *= spec.weakMultiplier();
            weakPoint(shooter);
        }
        if (swing != null && swing.victim != null && !swing.victim.equals(shooter)
                && swing.move.shape() instanceof Move.Shape.Grab grab) {
            swing.freed += damage / fullHealth;
            if (swing.freed >= grab.freeShare()) {
                host.feedback(swing.victim, host.messages().get("boss.grab.freed", Placeholder.unparsed("player", shooter.getName())));
                stagger(spec.posture().staggerTicks(), tick);
                return damage;
            }
        }
        if (state != State.STAGGER && !steadied && posture.take(tick, damage / fullHealth)) {
            stagger(spec.posture().staggerTicks(), tick);
        }
        return damage;
    }

    /** Whether the boss holds {@code player} in its grip, so they cannot shoot. */
    public boolean holds(Player player) {
        return swing != null && player.equals(swing.victim);
    }

    /** How far along a shot in {@code direction} first meets one of its orbs, if within {@code reach}. */
    public OptionalDouble orbAlong(Vector eye, Vector direction, double reach) {
        return nearestOrb(eye, direction, reach).map(orb -> Geometry.rayToBall(eye, direction, reach, orb.position, ORB_RADIUS))
                .orElse(OptionalDouble.empty());
    }

    /** Pops the first of its orbs that a shot along {@code direction} meets within {@code reach}; how far along it was. */
    public OptionalDouble intercept(Vector eye, Vector direction, double reach) {
        var found = nearestOrb(eye, direction, reach);
        if (found.isEmpty()) {
            return OptionalDouble.empty();
        }
        var nearest = found.get();
        double distance = Geometry.rayToBall(eye, direction, reach, nearest.position, ORB_RADIUS).orElse(reach);
        var world = mob.getWorld();
        var at = nearest.position;
        world.spawnParticle(Particle.POOF, at.getX(), at.getY(), at.getZ(), 12, 0.2, 0.2, 0.2, 0.05);
        world.spawnParticle(spec.style().particle(), at.getX(), at.getY(), at.getZ(), 10, 0.2, 0.2, 0.2, 0.03);
        world.playSound(at.toLocation(world), "minecraft:block.glass.break", SoundCategory.HOSTILE, 1, 1.4f);
        nearest.display.remove();
        orbs.remove(nearest);
        return OptionalDouble.of(distance);
    }

    private Optional<Orb> nearestOrb(Vector eye, Vector direction, double reach) {
        Orb nearest = null;
        double distance = reach;
        for (var orb : orbs) {
            var hit = Geometry.rayToBall(eye, direction, distance, orb.position, ORB_RADIUS);
            if (hit.isPresent()) {
                distance = hit.getAsDouble();
                nearest = orb;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** It fell: everything ends, and whoever listens hears of it. */
    public void defeated() {
        end();
        listener.defeated();
    }

    /** Takes away its bar, its orbs, its burning ground and its grip. */
    public void end() {
        Bukkit.getServer().hideBossBar(bar);
        interrupt();
        orbs.forEach(orb -> orb.display.remove());
        orbs.clear();
        burning.clear();
        if (mob.isValid()) {
            mob.setAware(true);
        }
    }

    private void enter(int reached, int tick) {
        phase = reached;
        var current = spec.phase(phase);
        bar.color(current.bar());
        bar.name(host.messages().get(barKey()));
        String announce = "boss." + key + ".phase-" + phase + ".announce";
        if (host.messages().has(announce)) {
            host.broadcast(announce);
        }
        listener.phase(phase);
        interrupt();
        state = State.CHASE;
        current.roar().map(spec.moves()::get).ifPresentOrElse(roar -> begin(roar, Optional.empty(), tick, true), () -> chase(tick));
    }

    private Optional<Move> pick(Player target, boolean chained) {
        double distance = mob.getLocation().distance(target.getLocation());
        var moves = level(target) ? spec.moves().values() : spec.moves().values().stream().filter(Move::reachesOffFloor).toList();
        return picker.pick(moves, phase, distance, chained, ThreadLocalRandom.current().nextDouble());
    }

    /** The nearest fighter it can see, one on its own floor before one above or below it. */
    private Optional<Player> target() {
        var at = mob.getLocation();
        return host.fighters().stream().filter(player -> player.getWorld().equals(at.getWorld()))
                .sorted(Comparator.comparing((Player player) -> !level(player))
                        .thenComparingDouble(player -> player.getLocation().distanceSquared(at)))
                .filter(mob::hasLineOfSight).findFirst();
    }

    /**
     * A chase that has gained nothing on the fighters for its patience reaches for the nearest of them in its own room, seen or not:
     * with a leap that finds floor near them or a thrown orb, else with its phase's roar; failing both it chases on.
     */
    private void reach(int tick) {
        var at = mob.getLocation();
        var nearest = host.fighters().stream().filter(player -> player.getWorld().equals(at.getWorld()) && host.within(mob, player.getLocation()))
                .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(at)));
        if (nearest.isEmpty() || !pursuit.stalled(tick, nearest.get().getLocation().distance(at))) {
            return;
        }
        pursuit.restart(tick);
        var prey = nearest.get();
        var moves = spec.moves().values().stream()
                .filter(move -> !(move.shape() instanceof Move.Shape.Leap) || land(prey.getLocation().toVector(), move).isPresent()).toList();
        picker.reach(moves, phase, spec.phase(phase).roar().map(spec.moves()::get), ThreadLocalRandom.current().nextDouble())
                .ifPresent(move -> begin(move, move.reachesOffFloor() ? Optional.of(prey) : Optional.empty(), tick, !move.reachesOffFloor()));
    }

    private boolean level(Player player) {
        return Math.abs(player.getLocation().getY() - mob.getLocation().getY()) < Geometry.REACH;
    }

    private void begin(Move move, Optional<Player> target, int tick, boolean chained) {
        int windup = Math.max(move.clips().lead(), Math.max(1, (int) Math.round(move.windupTicks() * spec.phase(phase).windup())));
        var here = mob.getLocation();
        var aim = target.map(player -> player.getLocation().toVector()).orElseGet(here::toVector);
        float yaw = target.flatMap(player -> yawTo(here, player.getLocation())).orElse(mob.getBodyYaw());
        swing = new Swing(move, tick, windup, chained, target, aim, yaw);
        state = State.MOVE;
        picker.picked(move);
        mob.setAware(false);
        mob.getPathfinder().stopPathfinding();
        if (move.shape() instanceof Move.Shape.Roar) {
            invulnerableUntil = swing.activeEnd;
        }
        if (move.clips().lead() == 0 || windup == move.clips().lead()) {
            move.clips().windup().ifPresent(clip -> host.play(mob, clip));
        }
    }

    private void run(Swing current, int tick) {
        if (tick < current.strikeAt) {
            windup(current, tick);
            return;
        }
        if (tick == current.strikeAt) {
            strike(current, tick);
        }
        if (swing == current && tick < current.activeEnd) {
            act(current, tick);
        }
        if (swing == current && tick == current.activeEnd) {
            release(current, tick);
        }
        if (swing == current && tick >= current.endAt()) {
            chase(tick);
        }
    }

    private void windup(Swing current, int tick) {
        var here = mob.getLocation();
        current.target.filter(player -> tick < current.start + LOCK_SHARE * (current.strikeAt - current.start)).filter(host::fighting)
                .filter(player -> player.getWorld().equals(here.getWorld())).ifPresent(player -> {
            current.aim = player.getLocation().toVector();
            yawTo(here, player.getLocation()).ifPresent(yaw -> current.yaw = yaw);
        });
        mob.setRotation(current.yaw, 0);
        int lead = current.move.clips().lead();
        if (lead > 0 && tick == current.strikeAt - lead && tick > current.start) {
            current.move.clips().windup().ifPresent(clip -> host.play(mob, clip));
        }
        int windup = current.strikeAt - current.start;
        double progress = (tick - current.start) / (double) windup;
        if ((tick - current.start) % SOUND_TICKS == 0) {
            mob.getWorld().playSound(here, spec.style().windupSound(), SoundCategory.HOSTILE, 1.3f, (float) (0.5 + 1.3 * progress));
        }
        if ((tick - current.start) % 2 == 0) {
            draw(current, here.toVector(), progress);
        }
    }

    private void draw(Swing current, Vector origin, double progress) {
        var world = mob.getWorld();
        var facing = Geometry.facing(current.yaw);
        switch (current.move.shape()) {
            case Move.Shape.Slam slam -> telegraph.circle(world, origin.clone().add(facing.multiply(slam.offset())), slam.radius(), progress);
            case Move.Shape.Sweep sweep -> telegraph.cone(world, origin, facing, sweep.angle(), sweep.range(), progress);
            case Move.Shape.Charge charge -> telegraph.lane(world, origin, facing,
                    lane(origin, facing, charge.speed() * current.move.activeTicks()), charge.width(), progress);
            case Move.Shape.Leap leap -> telegraph.circle(world, landing(current), leap.radius(), progress);
            case Move.Shape.Shockwave wave -> {
                telegraph.ring(world, origin, wave.radius());
                telegraph.closing(world, origin, wave.radius() * (1 - progress));
            }
            case Move.Shape.Grab grab -> telegraph.cone(world, origin, facing, grab.angle(), grab.range(), progress);
            case Move.Shape.Projectile projectile -> {
                telegraph.circle(world, current.aim, projectile.radius(), progress);
                var hand = hand(facing);
                world.spawnParticle(spec.style().particle(), hand, 1 + (int) (progress * 6), 0.15, 0.15, 0.15, 0.01);
            }
            case Move.Shape.Roar roar -> telegraph.circle(world, origin, roar.radius(), progress);
        }
    }

    private void strike(Swing current, int tick) {
        steadied = false;
        var here = mob.getLocation();
        current.origin = here.toVector();
        current.direction = Geometry.facing(current.yaw);
        current.startedOpen = host.open(here);
        current.move.clips().strike().ifPresent(clip -> host.play(mob, clip));
        switch (current.move.shape()) {
            case Move.Shape.Slam slam -> {
                var center = current.origin.clone().add(current.direction.clone().multiply(slam.offset()));
                impact(center, slam.radius());
                hitCircle(current, center, slam.radius());
                hazard(current.move, center, tick);
            }
            case Move.Shape.Sweep sweep -> {
                sound(here);
                var reach = current.direction.clone().multiply(sweep.range() / 2);
                mob.getWorld().spawnParticle(spec.style().particle(), here.clone().add(reach).add(0, 1, 0), 40,
                        sweep.range() / 4, 0.4, sweep.range() / 4, 0.03);
                for (var fighter : host.fighters()) {
                    var feet = fighter.getLocation().toVector();
                    if (Geometry.inCone(current.origin, current.direction, sweep.angle(), sweep.range(), feet)) {
                        hit(current, fighter, feet.subtract(current.origin));
                    }
                }
            }
            case Move.Shape.Charge ignored -> sound(here);
            case Move.Shape.Leap leap -> {
                current.aim = landing(current);
                mob.getWorld().spawnParticle(Particle.CLOUD, here, 12, 0.5, 0.1, 0.5, 0.05);
            }
            case Move.Shape.Shockwave ignored -> impact(current.origin, 1.5);
            case Move.Shape.Grab grab -> seize(current, grab, tick);
            case Move.Shape.Projectile projectile -> launch(current, projectile);
            case Move.Shape.Roar roar -> {
                impact(current.origin, roar.radius());
                hitCircle(current, current.origin, roar.radius());
                if (mob.isValid()) {
                    roar.adds().ifPresent(adds -> host.summon(adds.kind(), adds.count(), here));
                }
            }
        }
    }

    private void act(Swing current, int tick) {
        switch (current.move.shape()) {
            case Move.Shape.Charge charge -> charge(current, charge, tick);
            case Move.Shape.Leap leap -> leap(current, leap, tick);
            case Move.Shape.Shockwave wave -> shockwave(current, wave, tick);
            case Move.Shape.Grab ignored -> hold(current, tick);
            case Move.Shape.Slam ignored -> { }
            case Move.Shape.Sweep ignored -> { }
            case Move.Shape.Projectile ignored -> { }
            case Move.Shape.Roar ignored -> { }
        }
    }

    /** The active part ends: a held fighter is thrown, and in a phase with combos the next move may follow at once. */
    private void release(Swing current, int tick) {
        current.move.clips().end().ifPresent(clip -> host.play(mob, clip));
        if (current.victim != null) {
            var thrown = current.direction.clone().multiply(current.move.knockback()).setY(0.6);
            current.victim.setVelocity(thrown);
            current.victim = null;
        }
        if (!current.chained && ThreadLocalRandom.current().nextDouble() < spec.phase(phase).combo()) {
            var target = current.target.filter(host::fighting).filter(mob::hasLineOfSight).or(this::target);
            var next = target.flatMap(player -> pick(player, true));
            if (next.isPresent()) {
                begin(next.get(), target, tick, true);
                return;
            }
        }
        exposedUntil = Math.max(exposedUntil, tick + current.move.exposedTicks());
    }

    private void chase(int tick) {
        interrupt();
        state = State.CHASE;
        readyAt = tick + spec.gapTicks();
        pursuit.restart(tick);
        if (mob.isValid()) {
            mob.setAware(true);
        }
    }

    /** Stops the running move and lets go of whoever it holds. */
    private void interrupt() {
        if (swing != null && swing.victim != null) {
            swing.victim.setVelocity(new Vector(0, 0.2, 0));
        }
        swing = null;
    }

    private void stagger(int ticks, int tick) {
        interrupt();
        posture.reset();
        steadied = true;
        state = State.STAGGER;
        staggerUntil = tick + ticks;
        exposedUntil = Math.max(exposedUntil, staggerUntil);
        mob.setAware(false);
        mob.getPathfinder().stopPathfinding();
        spec.staggerClip().ifPresent(clip -> host.play(mob, clip));
        mob.getWorld().playSound(mob.getLocation(), "minecraft:entity.iron_golem.damage", SoundCategory.HOSTILE, 1.6f, 0.5f);
    }

    private void charge(Swing current, Move.Shape.Charge charge, int tick) {
        var at = mob.getLocation();
        var step = current.direction.clone().multiply(charge.speed());
        var next = at.clone().add(step);
        if (blocked(at, current.direction, charge.speed() + 0.4) || walled(step) || current.startedOpen && !host.open(next)) {
            mob.getWorld().spawnParticle(Particle.EXPLOSION, at.clone().add(current.direction).add(0, 1, 0), 1);
            stagger(charge.stunTicks(), tick);
            return;
        }
        next.setDirection(current.direction);
        mob.teleport(next);
        mob.getWorld().spawnParticle(spec.style().particle(), next.getX(), next.getY() + 0.3, next.getZ(), 4, 0.3, 0.1, 0.3, 0.01);
        if ((tick - current.strikeAt) % SOUND_TICKS == 0) {
            mob.getWorld().playSound(next, "minecraft:entity.ravager.step", SoundCategory.HOSTILE, 1.2f, 0.8f);
        }
        for (var fighter : host.fighters()) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.inLane(at.toVector(), current.direction, charge.speed(), charge.width(), feet)) {
                var side = new Vector(current.direction.getZ(), 0, -current.direction.getX());
                if (side.dot(feet.clone().subtract(at.toVector())) < 0) {
                    side.multiply(-1);
                }
                hit(current, fighter, side.add(current.direction.clone().multiply(0.4)));
            }
        }
    }

    private void leap(Swing current, Move.Shape.Leap leap, int tick) {
        int flight = tick - current.strikeAt + 1;
        int ticks = current.activeEnd - current.strikeAt;
        var position = Geometry.arc(current.origin, current.aim, leap.height(), flight / (double) ticks);
        mob.teleport(position.toLocation(mob.getWorld(), current.yaw, 0));
        mob.setVelocity(new Vector());
        if (flight % 2 == 0) {
            telegraph.circle(mob.getWorld(), current.aim, leap.radius(), 1);
        }
        if (flight == ticks) {
            impact(current.aim, leap.radius());
            hitCircle(current, current.aim, leap.radius());
            hazard(current.move, current.aim, tick);
        }
    }

    private void shockwave(Swing current, Move.Shape.Shockwave wave, int tick) {
        int ticks = current.activeEnd - current.strikeAt;
        double radius = wave.radius() * (tick - current.strikeAt + 1) / ticks;
        double width = Math.max(RING_WIDTH, wave.radius() / ticks / 2);
        var world = mob.getWorld();
        var origin = current.origin;
        int points = Math.clamp((int) Math.ceil(2 * Math.PI * radius / 0.5), 8, 64);
        for (int point = 0; point < points; point++) {
            double angle = 2 * Math.PI * point / points;
            world.spawnParticle(spec.style().particle(), origin.getX() + Math.cos(angle) * radius, origin.getY() + 0.2,
                    origin.getZ() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0.005);
        }
        telegraph.closing(world, origin, radius);
        for (var fighter : host.fighters()) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.onRing(origin, radius, width, feet)) {
                hit(current, fighter, feet.subtract(origin));
            }
        }
    }

    private void seize(Swing current, Move.Shape.Grab grab, int tick) {
        sound(mob.getLocation());
        var caught = host.fighters().stream()
                .filter(fighter -> Geometry.inCone(current.origin, current.direction, grab.angle(), grab.range(), fighter.getLocation().toVector()))
                .min(Comparator.comparingDouble(fighter -> fighter.getLocation().toVector().distanceSquared(current.origin)));
        if (caught.isEmpty()) {
            current.activeEnd = tick;
            return;
        }
        current.victim = caught.get();
        if (host.fighters().size() == 1) {
            current.activeEnd = Math.min(current.activeEnd, tick + grab.soloHoldTicks());
        }
        host.broadcast("boss.grab.caught", Placeholder.unparsed("player", current.victim.getName()));
    }

    private void hold(Swing current, int tick) {
        var victim = current.victim;
        if (victim == null) {
            return;
        }
        if (!host.fighting(victim)) {
            current.victim = null;
            current.activeEnd = tick;
            return;
        }
        var spot = mob.getLocation().add(current.direction.clone().multiply(mob.getWidth() / 2 + HOLD_GAP));
        var at = victim.getLocation();
        if (host.open(spot) && spot.getBlock().isPassable() && spot.clone().add(0, 1, 0).getBlock().isPassable()
                && at.distanceSquared(spot) > 0.25) {
            spot.setYaw(at.getYaw());
            spot.setPitch(at.getPitch());
            victim.teleport(spot);
        }
        victim.setVelocity(new Vector(0, Math.min(0, victim.getVelocity().getY()), 0));
        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 6, false, false));
        if ((tick - current.strikeAt) % PULSE_TICKS == 0) {
            host.status(victim, host.messages().get("boss.grab.held"));
            if (current.move.damage() > 0) {
                victim.damage(damage * current.move.damage(), mob);
            }
        }
    }

    private void launch(Swing current, Move.Shape.Projectile projectile) {
        var world = mob.getWorld();
        var from = hand(current.direction);
        var aim = current.aim.clone().add(new Vector(0, 0.3, 0));
        world.playSound(from, "minecraft:entity.blaze.shoot", SoundCategory.HOSTILE, 1.6f, 0.6f);
        var display = world.spawn(from, ItemDisplay.class, shown -> {
            shown.setPersistent(false);
            shown.setItemStack(ItemStack.of(projectile.item()));
            shown.setBillboard(Display.Billboard.CENTER);
            shown.setTeleportDuration(1);
            shown.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(projectile.scale()), new AxisAngle4f()));
        });
        orbs.add(new Orb(display, from.toVector(), aim, current.move, projectile));
    }

    /** Moves an orb on; whether it burst or vanished. */
    private boolean fly(Orb orb, int tick) {
        if (!orb.display.isValid()) {
            return true;
        }
        var world = mob.getWorld();
        orb.position.add(orb.velocity);
        orb.travelled += orb.shape.speed();
        var at = orb.position;
        boolean arrived = orb.travelled >= orb.distance;
        boolean wall = !world.getBlockAt(at.getBlockX(), at.getBlockY(), at.getBlockZ()).isPassable();
        boolean touched = host.fighters().stream().anyMatch(fighter -> fighter.getWorld().equals(world)
                && fighter.getLocation().toVector().add(new Vector(0, BODY, 0)).distanceSquared(at) <= ORB_TOUCH * ORB_TOUCH);
        if (arrived || wall || touched) {
            var center = arrived ? orb.aim : at;
            orb.display.remove();
            impact(center, orb.shape.radius());
            for (var fighter : host.fighters()) {
                var feet = fighter.getLocation().toVector();
                if (Geometry.inCircle(center, orb.shape.radius(), feet)) {
                    wound(fighter, orb.move, feet.subtract(center));
                }
            }
            hazard(orb.move, center, tick);
            return true;
        }
        orb.display.teleport(at.toLocation(world));
        world.spawnParticle(spec.style().particle(), at.getX(), at.getY(), at.getZ(), 2, 0.1, 0.1, 0.1, 0.01);
        if (tick % 2 == 0) {
            telegraph.ring(world, orb.aim, orb.shape.radius());
        }
        return false;
    }

    /** Burning ground; whether it went out. */
    private boolean smoulder(Burning zone, int tick) {
        if (tick >= zone.until()) {
            return true;
        }
        var world = mob.getWorld();
        var random = ThreadLocalRandom.current();
        if (tick % 2 == 0) {
            for (int flame = 0; flame < 4; flame++) {
                double angle = random.nextDouble(Math.PI * 2);
                double radius = zone.radius() * Math.sqrt(random.nextDouble());
                world.spawnParticle(spec.style().particle(), zone.center().getX() + Math.cos(angle) * radius, zone.center().getY() + 0.1,
                        zone.center().getZ() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0.01);
            }
        }
        if (tick % 10 == 0) {
            telegraph.ring(world, zone.center(), zone.radius());
        }
        if ((zone.until() - tick) % PULSE_TICKS == 0) {
            for (var fighter : host.fighters()) {
                if (Geometry.inCircle(zone.center(), zone.radius(), fighter.getLocation().toVector())) {
                    fighter.damage(zone.damage(), mob);
                }
            }
        }
        return false;
    }

    private void hazard(Move move, Vector center, int tick) {
        move.hazard().filter(hazard -> phase >= hazard.fromPhase()).ifPresent(hazard -> burning.add(
                new Burning(center.clone(), hazard.radius(), damage * hazard.damage(), tick + hazard.ticks())));
    }

    private void hitCircle(Swing current, Vector center, double radius) {
        for (var fighter : host.fighters()) {
            var feet = fighter.getLocation().toVector();
            if (Geometry.inCircle(center, radius, feet)) {
                hit(current, fighter, feet.subtract(center));
            }
        }
    }

    /** Hurts a fighter once per move and throws them along {@code away}. */
    private void hit(Swing current, Player fighter, Vector away) {
        if (current.struck.add(fighter.getUniqueId())) {
            wound(fighter, current.move, away);
        }
    }

    private void wound(Player fighter, Move move, Vector away) {
        if (move.damage() > 0) {
            fighter.damage(damage * move.damage(), mob);
        }
        var push = away.setY(0);
        push = push.lengthSquared() == 0 ? facing() : push.normalize();
        fighter.setVelocity(push.multiply(move.knockback()).setY(Math.min(0.8, 0.3 + 0.2 * move.knockback())));
    }

    private void impact(Vector center, double radius) {
        var world = mob.getWorld();
        int count = (int) Math.clamp(radius * radius * 6, 8, 120);
        world.spawnParticle(spec.style().particle(), center.getX(), center.getY() + 0.2, center.getZ(), count, radius / 2, 0.15, radius / 2, 0.02);
        world.spawnParticle(Particle.EXPLOSION, center.getX(), center.getY() + 0.3, center.getZ(), 1);
        sound(center.toLocation(world));
    }

    private void sound(Location at) {
        at.getWorld().playSound(at, spec.style().strikeSound(), SoundCategory.HOSTILE, 1.6f, 0.8f);
    }

    private void weakPoint(Player shooter) {
        var at = mob.getLocation().add(0, height() * 0.6, 0);
        mob.getWorld().spawnParticle(Particle.CRIT, at, 14, 0.3, 0.3, 0.3, 0.3);
        shooter.playSound(at, "minecraft:entity.player.attack.crit", SoundCategory.HOSTILE, 1, 0.7f);
        shooter.playSound(at, "minecraft:block.amethyst_block.break", SoundCategory.HOSTILE, 1, 1.4f);
        host.weakPointHit();
    }

    /** Where the swing's leap lands, found again only when its aim moves to another block; where it stands if nowhere. */
    private Vector landing(Swing current) {
        var key = current.aim.toBlockVector();
        if (!key.equals(current.landingFor)) {
            current.landingFor = key;
            current.landing = land(current.aim, current.move).orElseGet(() -> mob.getLocation().toVector());
        }
        return current.landing.clone();
    }

    /** The open floor nearest {@code aim}, or nearest as far towards it as the leap reaches, that the boss fits on; never beyond its reach. */
    private Optional<Vector> land(Vector aim, Move leap) {
        var from = mob.getLocation().toVector();
        var offset = aim.clone().subtract(from);
        double limit = leap.maxRange() * 1.25;
        var goal = offset.length() <= limit ? aim : from.add(offset.normalize().multiply(limit));
        return nearestFit(goal);
    }

    /**
     * The spot within a few blocks of {@code around}, nearest first, where the boss stands on floor that fighters may
     * enter, its body clear of every wall and ceiling.
     */
    public Optional<Vector> nearestFit(Vector around) {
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

    /** How far a charge from {@code origin} runs before the first wall, up to {@code length}. */
    private double lane(Vector origin, Vector direction, double length) {
        var world = mob.getWorld();
        var hit = world.rayTraceBlocks(origin.toLocation(world).add(0, SHINS_AND_SHOULDERS[0], 0), direction, length, FluidCollisionMode.NEVER, true);
        return hit == null ? length : hit.getHitPosition().setY(origin.getY()).distance(origin);
    }

    private Location hand(Vector facing) {
        return mob.getLocation().add(facing.clone().multiply(0.8)).add(0, height() * 0.75, 0);
    }

    /** How tall the boss is drawn, which its model sets rather than the mob beneath. */
    private double height() {
        return host.height(mob);
    }

    private Vector facing() {
        return Geometry.facing(mob.getBodyYaw());
    }

    public double healthShare() {
        var max = mob.getAttribute(Attribute.MAX_HEALTH);
        return max == null || max.getValue() <= 0 ? 1 : mob.getHealth() / max.getValue();
    }

    private String barKey() {
        return "boss." + key + ".phase-" + phase + ".bar";
    }

    private static Optional<Float> yawTo(Location from, Location to) {
        var toward = to.toVector().subtract(from.toVector()).setY(0);
        return toward.lengthSquared() == 0 ? Optional.empty() : Optional.of(Geometry.yaw(toward));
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
