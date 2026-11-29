package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.Blow;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/**
 * One boss's fight. Between strings it circles or walks after the fighter its aggro picks; then it plays a string of
 * moves, each link chosen by how the last one went, and recovers with its back open after the last. Blows wear down its
 * stance until it collapses, and falling health moves it into its next phase. Everything it put into the world goes
 * with {@link #end}.
 */
public final class BossFight {

    /** Hears what happens in one fight, such as a quest that waits for its boss to fall. */
    public interface Listener {

        Listener NONE = new Listener() { };

        default void phase(int phase) { }

        default void defeated() { }

        /** A move {@link BossFight#script} asked for ended its active part with the boss standing {@code at}. */
        default void scripted(String move, Location at) { }
    }

    private enum State { CHASE, STRING, STUNNED, BROKEN }

    private record Script(Move move, Vector aim) { }

    private record Forced(Move move, boolean links) { }

    private record Link(Move move, int delay, String why) { }

    private static final int PICK_TICKS = 5;
    private static final int BAR_TICKS = 5;
    private static final int FORGET_TICKS = 40;
    private static final int CRACK_LINES = 10;
    private static final int PULSE_TICKS = 3;
    private static final int[] PULSE = {3, 5, 8, 5};

    private final BossHost host;
    private final Mob mob;
    private final String key;
    private final BossSpec spec;
    private final double fullHealth;
    private final BossSpec.Pressure pressure;
    private final BossBar bar;
    private final Stance stance;
    private final MovePicker picker = new MovePicker();
    private final Pursuit pursuit;
    private final Aggro aggro;
    private final Motion motion = new Motion();
    private final Missiles missiles;
    private final Attack attack;
    private final Footwork footwork;
    private final Deque<Script> scripts = new ArrayDeque<>();
    private final Map<UUID, Integer> unreachable = new HashMap<>();
    private Listener listener = Listener.NONE;
    private State state = State.CHASE;
    private Swing swing;
    private Move next;
    private int nextAt;
    private Optional<Player> target = Optional.empty();
    private Optional<Forced> forced = Optional.empty();
    private Optional<UUID> wornBy = Optional.empty();
    private boolean links;
    private boolean combed;
    private boolean scripted;
    private boolean opened;
    private boolean coreOpen;
    private int phase = 1;
    private int reached = 1;
    private int strings;
    private int stunUntil;
    private int exposedUntil;
    private int invulnerableUntil;
    private int lastDodge = Integer.MIN_VALUE / 2;
    private int readsAgainAt;
    private int farSince = -1;

    /**
     * {@code key} names the boss's texts, {@code boss.<key>.phase-<n>.bar} above all; {@code fullHealth} is its health
     * in the points a hit deals and {@code damage} what a move with a damage share of 1 deals. {@code pressure} speeds
     * its wind-ups and shortens its pauses for the run's difficulty.
     */
    public BossFight(BossHost host, Mob mob, String key, BossSpec spec, BossSpec.Pressure pressure, double fullHealth, double damage,
                     int tick) {
        this.host = host;
        this.mob = mob;
        this.key = key;
        this.spec = spec;
        this.pressure = pressure;
        this.fullHealth = fullHealth;
        var telegraph = new Telegraph(spec.style());
        var hits = new Hits(host, mob, spec.style(), damage, spec.maxHit());
        this.stance = new Stance(spec.stance(), host.teamSize(), tick);
        this.pursuit = new Pursuit(spec.reachTicks(), tick);
        this.aggro = new Aggro(spec.aggro());
        this.missiles = new Missiles(hits, telegraph, spec.style());
        this.attack = new Attack(host, mob, spec, hits, missiles, telegraph, motion);
        this.footwork = new Footwork(host, mob, spec.footwork(), pressure.pause());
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

    public double healthShare() {
        var max = mob.getAttribute(Attribute.MAX_HEALTH);
        return max == null || max.getValue() <= 0 ? 1 : mob.getHealth() / max.getValue();
    }

    /** One line on what it does now and how much stance it has left, for /zdebug. */
    public String describe() {
        var doing = switch (state) {
            case CHASE -> "chase, " + footwork.pace().name().toLowerCase(Locale.ROOT);
            case STRING -> swing == null ? "between links" : swing.move.id() + (swing.recovering() ? " recovering" : "");
            case STUNNED -> "stunned";
            case BROKEN -> "collapsed";
        };
        return String.format(Locale.ROOT, "%s, stance %.0f/%.0f", doing, stance.points(), stance.full());
    }

    /** Plays {@code move} alone, without its follow-ups, as soon as it may pick again, whatever its range and phase. */
    public boolean force(String move) {
        return force(move, false);
    }

    /** Plays {@code move} with every link that follows it, as soon as it may pick again, whatever its range and phase. */
    public boolean forceString(String move) {
        return force(move, true);
    }

    /**
     * Plays {@code move} towards {@code aim} as its next action, before the fight's opening roar and whether or not
     * fighters are near, then fights on; the listener hears when its active part ends. Whether it has that move.
     */
    public boolean script(String move, Vector aim) {
        var found = spec.moves().get(move);
        if (found == null) {
            return false;
        }
        scripts.add(new Script(found, aim.clone()));
        return true;
    }

    /** Its roars call their adds at {@code at}, such as the opening of its chamber, rather than through the windows. */
    public void addsFrom(Location at) {
        attack.addsFrom(at);
    }

    /** Sets its stance to {@code share} of its full stance; at 0 it collapses at its next opening. */
    public void stance(double share, int tick) {
        stance.set(share, tick);
    }

    /**
     * Drops its health just below where {@code target} begins, so it enters that phase at its next opening; false for a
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

    /** Whether a move, a stun, a collapse or its own footwork holds it, so the horde's walking leaves it be. */
    public boolean busy(int tick) {
        return state != State.CHASE || footwork.moving(tick);
    }

    /** Whether it walks after a fighter, rather than circling, attacking or standing. */
    public boolean walking() {
        return state == State.CHASE && footwork.pace() == Footwork.Pace.WALK;
    }

    /** {@code engaged} once the boss is inside with fighters to go for; until then it only plays what was scripted. */
    public void tick(int tick, boolean engaged) {
        if (!mob.isValid()) {
            return;
        }
        var fighters = fighters();
        var room = fighters.stream().filter(player -> host.within(mob, player.getLocation())).toList();
        sample(fighters, tick);
        if (tick % BAR_TICKS == 0) {
            bar.progress((float) Math.clamp(healthShare(), 0, 1));
            Bukkit.getServer().showBossBar(bar);
        }
        missiles.tick(tick, room);
        if (!mob.isValid()) {
            return;
        }
        stance.tick(tick);
        reached = Math.max(reached, spec.phaseAt(healthShare()));
        attack.hold(tick);
        if (!mob.isValid()) {
            return;
        }
        if (!turns(tick, fighters)) {
            switch (state) {
                case CHASE -> chase(tick, engaged, fighters);
                case STRING -> string(tick, room);
                case STUNNED -> {
                    dazed(tick);
                    if (tick >= stunUntil) {
                        calm(tick, false, fighters);
                    }
                }
                case BROKEN -> {
                    dazed(tick);
                    if (!stance.collapsed(tick)) {
                        stance.rise(tick);
                        calm(tick, false, fighters);
                    }
                }
            }
        }
        core(tick);
    }

    /**
     * The damage a fighter's blow deals: none while it is invulnerable or from a grenade, more into its core from behind
     * while that lies open, and a riposte for the first knife into the core of a collapsed boss. Every blow also wears
     * down its stance, counts for its aggro and pries at its grip on a teammate. Here and at its collapse the host
     * hears of each blow that struck the open core, broke it or was the riposte.
     */
    public double shot(Blow blow, int tick) {
        var shooter = blow.shooter();
        if (tick < invulnerableUntil) {
            shooter.playSound(mob.getLocation(), "minecraft:item.shield.block", SoundCategory.HOSTILE, 0.8f, 0.8f);
            return 0;
        }
        boolean core = blow.kind() != Blow.Kind.BURN && Geometry.behind(facing(), blow.from().clone().subtract(mob.getLocation().toVector()),
                spec.weakPoint().angle());
        double factor = core ? weakFactor(tick) : 1;
        double damage = blow.kind() == Blow.Kind.GRENADE ? 0 : blow.damage() * factor;
        if (stance.ripostes(blow.kind(), core, tick)) {
            damage = spec.stance().riposte() * fullHealth;
            riposte(shooter);
            host.impact(mob, shooter, BossHost.Impact.RIPOSTE);
        } else if (factor > 1 && damage > 0) {
            weakPoint();
            host.impact(mob, shooter, BossHost.Impact.WEAK_POINT);
        }
        if (stance.take(blow.kind(), blow.count(), core, swing != null && swing.armoured(tick, spec.stance().hyperarmour()), tick)) {
            wornBy = Optional.of(shooter.getUniqueId());
        }
        if (damage > 0) {
            aggro.dealt(shooter.getUniqueId(), damage, tick);
            attack.free(shooter, damage / fullHealth).ifPresent(grab -> {
                trace(() -> shooter.getName() + " frees the held fighter");
                calm(tick, true, fighters());
                exposedUntil = Math.max(exposedUntil, tick + grab.timing().exposedTicks());
            });
        }
        return damage;
    }

    /** Whether the boss holds {@code player} in its grip, so they cannot shoot. */
    public boolean holds(Player player) {
        return attack.holds(player);
    }

    /** How far along a shot in {@code direction} first meets one of its orbs, if within {@code reach}. */
    public OptionalDouble orbAlong(Vector eye, Vector direction, double reach) {
        return missiles.along(eye, direction, reach);
    }

    /** Pops the first of its orbs that a shot along {@code direction} meets within {@code reach}; how far along it was. */
    public OptionalDouble intercept(Vector eye, Vector direction, double reach) {
        return missiles.intercept(eye, direction, reach);
    }

    /**
     * The spot within a few blocks of {@code around}, nearest first, where the boss stands on floor that fighters may
     * enter, its body clear of every wall and ceiling.
     */
    public Optional<Vector> nearestFit(Vector around) {
        return attack.nearestFit(around);
    }

    /** It fell: everything ends, and whoever listens hears of it. */
    public void defeated() {
        end();
        listener.defeated();
    }

    /** Takes away its bar, its orbs, rubble and burning ground, its grip and whatever it was about to do. */
    public void end() {
        Bukkit.getServer().hideBossBar(bar);
        interrupt();
        missiles.clear();
        scripts.clear();
        forced = Optional.empty();
        if (mob.isValid()) {
            mob.setAware(true);
        }
    }

    private boolean force(String move, boolean links) {
        var found = spec.moves().get(move);
        if (found == null) {
            return false;
        }
        forced = Optional.of(new Forced(found, links));
        return true;
    }

    private void chase(int tick, boolean engaged, List<Player> fighters) {
        var script = scripts.poll();
        if (script != null) {
            scripted = true;
            trace(() -> "scripted " + script.move().id());
            start(script.move(), Optional.empty(), Optional.of(script.aim()), false, tick);
            return;
        }
        if (!engaged) {
            footwork.stop();
            return;
        }
        if (!opened) {
            opened = true;
            var roar = spec.phase(1).roar().map(spec.moves()::get);
            if (roar.isPresent()) {
                start(roar.get(), Optional.empty(), Optional.empty(), false, tick);
                return;
            }
        }
        if (forced.isPresent()) {
            var force = forced.get();
            forced = Optional.empty();
            var prey = choose(fighters, tick).or(() -> nearest(fighters));
            trace(() -> "forced " + force.move().id() + (force.links() ? " with its string" : ""));
            start(force.move(), prey, Optional.empty(), force.links(), tick);
            return;
        }
        if (punish(tick)) {
            return;
        }
        if (footwork.moving(tick)) {
            footwork.step(tick, target);
            return;
        }
        if (tick % PICK_TICKS == 0) {
            decide(tick, fighters);
        }
    }

    /** Between strings: a string at the target if one fits, the anti-camping moves, a reach for one it cannot walk to, or walking. */
    private void decide(int tick, List<Player> fighters) {
        if (!valid(target)) {
            target = choose(fighters, tick);
        }
        if (cheese(tick, fighters)) {
            return;
        }
        if (target.isEmpty()) {
            if (!reach(tick, fighters)) {
                nearest(fighters).ifPresentOrElse(player -> footwork.walk(player.getLocation(), tick), footwork::stop);
            }
            return;
        }
        var prey = target.get();
        double distance = flat(prey);
        double lane = lane(prey);
        var rules = spec.footwork();
        farSince = distance <= rules.far() ? -1 : farSince < 0 ? tick : farSince;
        boolean gap = farSince >= 0 && tick - farSince >= rules.farTicks();
        var move = picker.pick(spec.moves().values(), weights(distance, lane, level(prey), gap, tick), tick, false, roll());
        if (move.isEmpty() && gap) {
            move = picker.pick(spec.moves().values(), weights(distance, lane, level(prey), false, tick), tick, false, roll());
        }
        if (move.isPresent()) {
            var picked = move.get();
            String why = gap ? "gap closer" : "picks";
            trace(() -> why + " " + picked.id() + " at " + prey.getName() + String.format(Locale.ROOT, " %.1f away", distance));
            start(picked, target, Optional.empty(), true, tick);
        } else if (!reach(tick, fighters)) {
            footwork.walk(prey.getLocation(), tick);
        }
    }

    /**
     * How likely each move is for a target {@code distance} away, 0 for one that does not fit, such as a charge with only
     * {@code lane} blocks clear towards them.
     */
    private ToDoubleFunction<Move> weights(double distance, double lane, boolean level, boolean gap, int tick) {
        var gapClosers = spec.footwork().gapClosers();
        return move -> {
            var pick = move.pick();
            if (!pick.fits(phase, distance) || !move.runs(lane, distance) || !level && !move.reachesOffFloor() || gap && !gapClosers.contains(move.id())
                    || pick.afterDodgeTicks() > 0 && tick - lastDodge > pick.afterDodgeTicks()) {
                return 0;
            }
            return pick.weight();
        };
    }

    /**
     * A target close by that just started a reload gets one of its fast attacks at once, whatever its footwork was doing;
     * the read waits out its cooldown only once one fitted.
     */
    private boolean punish(int tick) {
        var read = spec.reads();
        if (tick < readsAgainAt || !valid(target)) {
            return false;
        }
        var prey = target.get();
        double distance = flat(prey);
        if (distance > read.reloadRange() || !host.reloading(prey, read.reloadTicks())) {
            return false;
        }
        var fitting = weights(distance, lane(prey), level(prey), false, tick);
        var move = picker.pick(spec.moves().values(), each -> each.damage() > 0 && each.timing().windup().min() <= read.fastTicks()
                ? fitting.applyAsDouble(each) : 0, tick, false, roll());
        if (move.isEmpty()) {
            return false;
        }
        readsAgainAt = tick + read.reloadCooldownTicks();
        var picked = move.get();
        trace(() -> "reads a reload: " + picked.id() + " at " + prey.getName());
        start(picked, target, Optional.empty(), true, tick);
        return true;
    }

    /**
     * A fighter in its room but off its floor for long enough brings down its debris, and longer still its flare,
     * whatever its phase, as soon as each is ready again.
     */
    private boolean cheese(int tick, List<Player> fighters) {
        if (spec.cheese().isEmpty()) {
            return false;
        }
        var cheese = spec.cheese().get();
        int longest = -1;
        Player camper = null;
        for (var fighter : fighters) {
            var id = fighter.getUniqueId();
            if (level(fighter) || !host.within(mob, fighter.getLocation())) {
                unreachable.remove(id);
                continue;
            }
            int since = unreachable.computeIfAbsent(id, ignored -> tick);
            if (tick - since > longest) {
                longest = tick - since;
                camper = fighter;
            }
        }
        if (tick % FORGET_TICKS == 0) {
            var present = fighters.stream().map(Player::getUniqueId).collect(Collectors.toSet());
            unreachable.keySet().retainAll(present);
        }
        var ids = longest >= cheese.flareTicks() ? List.of(cheese.debris(), cheese.flare())
                : longest >= cheese.debrisTicks() ? List.of(cheese.debris()) : List.<String>of();
        for (var id : ids) {
            var move = spec.moves().get(id);
            if (picker.ready(move, tick)) {
                var who = camper;
                int ticks = longest;
                trace(() -> id + ": " + who.getName() + " out of reach for " + ticks / 20 + " s");
                start(move, Optional.of(camper), Optional.empty(), true, tick);
                return true;
            }
        }
        return false;
    }

    /**
     * A chase that has gained nothing on the fighters for its patience reaches for the nearest of them in its own room, seen or not:
     * with a leap that finds floor near them or a thrown orb; failing both it chases on.
     */
    private boolean reach(int tick, List<Player> fighters) {
        var at = mob.getLocation();
        var nearest = fighters.stream().filter(player -> host.within(mob, player.getLocation()))
                .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(at)));
        if (nearest.isEmpty() || !pursuit.stalled(tick, nearest.get().getLocation().distance(at))) {
            return false;
        }
        pursuit.restart(tick);
        var prey = nearest.get();
        var moves = spec.moves().values().stream()
                .filter(move -> !(move.shape() instanceof Move.Shape.Leap) || attack.land(prey.getLocation().toVector(), move).isPresent()).toList();
        var move = picker.reach(moves, phase, tick, roll());
        move.ifPresent(found -> {
            trace(() -> "reaches for " + prey.getName() + " with " + found.id());
            start(found, Optional.of(prey), Optional.empty(), false, tick);
        });
        return move.isPresent();
    }

    /** Begins a string with {@code move}; with {@code links} its follow-ups and the phase's extra link may follow. */
    private void start(Move move, Optional<Player> target, Optional<Vector> aim, boolean links, int tick) {
        footwork.stop();
        this.target = target;
        this.links = links;
        combed = false;
        link(move, aim, tick);
    }

    private void link(Move move, Optional<Vector> aim, int tick) {
        var windup = move.timing().windup().times(spec.phase(phase).windup() * pressure.windup());
        swing = attack.begin(move, tick, windup.roll(roll()), windup.min(), target, aim);
        next = null;
        state = State.STRING;
        picker.picked(move, tick);
        if (move.invulnerable()) {
            invulnerableUntil = Math.max(invulnerableUntil, swing.activeEnd + move.timing().recoverTicks());
        }
    }

    /** {@code fighters} are those in its room, the only ones its moves reach. */
    private void string(int tick, List<Player> fighters) {
        if (swing == null) {
            if (next == null) {
                calm(tick, true, fighters);
            } else if (tick >= nextAt) {
                link(next, Optional.empty(), tick);
            } else {
                attack.turnTowards(target, next.aim().turn());
            }
            return;
        }
        var current = swing;
        var beat = attack.run(current, tick, phase, fighters);
        if (!mob.isValid()) {
            return;
        }
        switch (beat) {
            case FEINT -> {
                var into = spec.moves().get(current.move.feint().orElseThrow().into());
                trace(() -> current.move.id() + " feints into " + into.id());
                link(into, Optional.empty(), tick);
            }
            case WALLED -> {
                if (scripted) {
                    listener.scripted(current.move.id(), mob.getLocation());
                }
                trace(() -> current.move.id() + " runs into a wall");
                stun(tick, current.move.shape() instanceof Move.Shape.Charge charge ? charge.stunTicks() : 0);
            }
            case RELEASED -> released(current, tick, fighters);
            case DONE -> {
                strings++;
                calm(tick, true, fighters);
            }
            case WINDUP, ACTIVE, RECOVERING -> { }
        }
    }

    /** A link's active part ended: the next link follows, or the string's recovery begins. */
    private void released(Swing done, int tick, List<Player> fighters) {
        if (scripted) {
            listener.scripted(done.move.id(), mob.getLocation());
        }
        if (done.dodged) {
            lastDodge = tick;
        }
        var follow = links ? follow(done, done.dodged, tick, fighters) : Optional.<Link>empty();
        if (follow.isPresent()) {
            var link = follow.get();
            next = link.move();
            nextAt = tick + link.delay();
            swing = null;
            if (!(next.shape() instanceof Move.Shape.Toss)) {
                attack.release(done);
            }
            trace(() -> done.move.id() + " -> " + link.move().id() + " (" + link.why() + ", " + link.delay() + " t)");
            return;
        }
        attack.recover(done, tick);
        exposedUntil = Math.max(exposedUntil, tick + done.move.timing().exposedTicks());
    }

    /** The first follow-up whose condition holds, else once a string, by the phase's chance, the move it would pick next. */
    private Optional<Link> follow(Swing done, boolean dodged, int tick, List<Player> fighters) {
        if (!valid(target)) {
            target = choose(fighters, tick);
        }
        if (target.isEmpty()) {
            return Optional.empty();
        }
        var prey = target.get();
        var toward = prey.getLocation().toVector().subtract(mob.getLocation().toVector());
        double distance = flat(prey);
        double lane = lane(prey);
        var moment = new FollowUp.Moment(distance, Geometry.angleTo(facing(), toward), dodged, attack.carries());
        var current = spec.phase(phase);
        var clear = spec.followUps(done.move, phase).stream().filter(followUp -> spec.moves().get(followUp.move()).runs(lane, distance)).toList();
        var found = FollowUp.first(clear, moment, this::roll);
        if (found.isPresent()) {
            var followUp = found.get();
            return Optional.of(new Link(spec.moves().get(followUp.move()), paused(current.delay().orElse(followUp.delay())),
                    followUp.when().getClass().getSimpleName().toLowerCase(Locale.ROOT)));
        }
        if (combed || roll() >= current.combo()) {
            return Optional.empty();
        }
        combed = true;
        return picker.pick(spec.moves().values(), weights(distance, lane, level(prey), false, tick), tick, true, roll())
                .map(move -> new Link(move, paused(current.delay().orElse(Span.ZERO)), "extra link"));
    }

    private int paused(Span delay) {
        return (int) Math.round(delay.roll(roll()) * pressure.pause());
    }

    /** Back to chasing: after a string it circles or hops back, and it picks its target afresh. */
    private void calm(int tick, boolean afterString, List<Player> fighters) {
        interrupt();
        scripted = false;
        state = State.CHASE;
        pursuit.restart(tick);
        target = choose(fighters, tick);
        if (!afterString) {
            strings = 0;
            return;
        }
        var pace = footwork.after(strings, tick, target, ThreadLocalRandom.current());
        if (pace == Footwork.Pace.BACK) {
            strings = 0;
        }
        trace(() -> "after " + strings + " strings: " + pace.name().toLowerCase(Locale.ROOT) + target.map(player -> " around " + player.getName()).orElse(""));
    }

    /** Stops the running string and lets go of whoever it holds. */
    private void interrupt() {
        attack.cancel();
        footwork.stop();
        swing = null;
        next = null;
    }

    private boolean opening() {
        return state == State.CHASE || state == State.STRING && (swing == null || swing.recovering());
    }

    /**
     * At an opening a spent stance collapses it and lost health moves it into its next phase, before anything else it
     * could start there would put either off for a whole move; whether one did.
     */
    private boolean turns(int tick, List<Player> fighters) {
        if (!opening()) {
            return false;
        }
        if (stance.spent(tick)) {
            collapse(tick);
            return true;
        }
        if (reached > phase) {
            enter(reached, tick, fighters);
            return true;
        }
        return false;
    }

    private void collapse(int tick) {
        interrupt();
        state = State.BROKEN;
        strings = 0;
        stance.collapse(tick);
        exposedUntil = Math.max(exposedUntil, tick + spec.stance().breakTicks());
        mob.setAware(false);
        mob.getPathfinder().stopPathfinding();
        spec.stance().clip().ifPresent(clip -> host.play(mob, clip, 1));
        mob.getWorld().playSound(mob.getLocation(), "minecraft:entity.iron_golem.damage", SoundCategory.HOSTILE, 1.8f, 0.4f);
        mob.getWorld().playSound(mob.getLocation(), "minecraft:entity.ravager.stunned", SoundCategory.HOSTILE, 1.8f, 0.6f);
        host.hint("boss.break-hint");
        wornBy.flatMap(id -> fighters().stream().filter(player -> player.getUniqueId().equals(id)).findFirst())
                .ifPresent(breaker -> host.impact(mob, breaker, BossHost.Impact.BREAK));
        wornBy = Optional.empty();
        trace(() -> "collapses, its core open");
    }

    private void stun(int tick, int ticks) {
        interrupt();
        state = State.STUNNED;
        stunUntil = tick + ticks;
        exposedUntil = Math.max(exposedUntil, stunUntil);
        mob.setAware(false);
        mob.getPathfinder().stopPathfinding();
        spec.stunClip().ifPresent(clip -> host.play(mob, clip, 1));
        mob.getWorld().playSound(mob.getLocation(), "minecraft:entity.iron_golem.damage", SoundCategory.HOSTILE, 1.6f, 0.5f);
    }

    private void enter(int entered, int tick, List<Player> fighters) {
        phase = entered;
        var current = spec.phase(phase);
        bar.color(current.bar());
        bar.name(host.messages().get(barKey()));
        String base = "boss." + key + ".phase-" + phase;
        if (host.messages().has(base + ".title")) {
            host.announce(base);
        } else if (host.messages().has(base + ".announce")) {
            host.broadcast(base + ".announce");
        }
        listener.phase(phase);
        interrupt();
        if (current.crack() > 0) {
            crack(current.crack());
        }
        trace(() -> "enters phase " + phase);
        current.roar().map(spec.moves()::get).ifPresentOrElse(roar -> start(roar, Optional.empty(), Optional.empty(), false, tick),
                () -> calm(tick, false, fighters));
    }

    /** Cracks run out across the floor around it, in particles only. */
    private void crack(double radius) {
        var here = mob.getLocation();
        var world = mob.getWorld();
        var random = ThreadLocalRandom.current();
        for (int line = 0; line < CRACK_LINES; line++) {
            double angle = 2 * Math.PI * (line + random.nextDouble(0.6)) / CRACK_LINES;
            for (double along = 1.5; along <= radius; along += 0.7) {
                var at = here.clone().add(Math.cos(angle) * along, 0.1, Math.sin(angle) * along);
                var floor = at.getBlock().getRelative(BlockFace.DOWN);
                if (!floor.isPassable()) {
                    world.spawnParticle(Particle.BLOCK, at, 4, 0.2, 0.02, 0.2, floor.getBlockData());
                }
            }
        }
        world.playSound(here, "minecraft:block.deepslate.break", SoundCategory.HOSTILE, 3, 0.4f);
        world.playSound(here, "minecraft:entity.generic.explode", SoundCategory.HOSTILE, 2, 0.5f);
    }

    private void dazed(int tick) {
        if (tick % 4 == 0) {
            var head = mob.getLocation().add(0, host.height(mob) + 0.3, 0);
            mob.getWorld().spawnParticle(Particle.ENCHANTED_HIT, head, 4, 0.3, 0.1, 0.3, 0);
        }
    }

    /** The fighter its aggro picks among those in its room, one on its own floor before one above or below it. */
    private Optional<Player> choose(List<Player> fighters, int tick) {
        var room = fighters.stream().filter(player -> host.within(mob, player.getLocation())).toList();
        var level = room.stream().filter(this::level).toList();
        var pool = level.isEmpty() ? room : level;
        var candidates = pool.stream().map(player -> new Aggro.Candidate(player.getUniqueId(), flat(player))).toList();
        return aggro.pick(candidates, tick, this::roll).flatMap(id -> pool.stream().filter(player -> player.getUniqueId().equals(id)).findFirst());
    }

    private Optional<Player> nearest(List<Player> fighters) {
        var at = mob.getLocation();
        return fighters.stream().min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(at)));
    }

    private boolean valid(Optional<Player> player) {
        return player.filter(host::fighting).filter(each -> each.getWorld().equals(mob.getWorld()))
                .filter(each -> host.within(mob, each.getLocation())).isPresent();
    }

    /** The fighters in its world, read once a tick. */
    private List<Player> fighters() {
        var world = mob.getWorld();
        return host.fighters().stream().filter(player -> player.getWorld().equals(world)).toList();
    }

    private void sample(List<Player> fighters, int tick) {
        for (var fighter : fighters) {
            var at = fighter.getLocation();
            motion.sample(fighter.getUniqueId(), at.getX(), at.getY(), at.getZ(), tick);
        }
        if (tick % FORGET_TICKS == 0) {
            motion.retain(fighters.stream().map(Player::getUniqueId).toList());
        }
    }

    private boolean level(Player player) {
        return Math.abs(player.getLocation().getY() - mob.getLocation().getY()) < Geometry.REACH;
    }

    private double flat(Player player) {
        return Geometry.flat(player.getLocation().toVector(), mob.getLocation().toVector());
    }

    /** How far it could run at {@code player} before a wall, up to where they stand. */
    private double lane(Player player) {
        var here = mob.getLocation().toVector();
        var toward = player.getLocation().toVector().subtract(here).setY(0);
        double distance = toward.length();
        return distance == 0 ? 0 : attack.lane(here, toward.multiply(1 / distance), distance);
    }

    /** How much more a hit on its core deals now: most just after a move, less stunned or collapsed, nothing extra otherwise. */
    private double weakFactor(int tick) {
        var weak = spec.weakPoint();
        if (stance.collapsed(tick)) {
            return weak.broken();
        }
        if (state == State.STUNNED) {
            return weak.stunned();
        }
        return tick < exposedUntil ? weak.exposed() : 1;
    }

    /**
     * While its core lies open a pulsing light rises from its back, its opening flares with a chime and its closing puffs
     * out with a lower one, so the window shows to everyone without a word in chat.
     */
    private void core(int tick) {
        boolean open = tick < exposedUntil;
        if (!open && !coreOpen) {
            return;
        }
        var world = mob.getWorld();
        var back = mob.getLocation().add(facing().multiply(-0.5)).add(0, host.height(mob) * 0.6, 0);
        var above = back.clone().add(0, host.height(mob) * 0.3, 0);
        if (open != coreOpen) {
            coreOpen = open;
            if (open) {
                world.spawnParticle(Particle.END_ROD, above, 18, 0.3, 0.3, 0.3, 0.12);
                world.playSound(back, "minecraft:block.amethyst_block.resonate", SoundCategory.HOSTILE, 1.8f, 1.4f);
                world.playSound(back, "minecraft:block.note_block.chime", SoundCategory.HOSTILE, 1.4f, 1.6f);
            } else {
                world.spawnParticle(Particle.SMOKE, back, 10, 0.25, 0.25, 0.25, 0.02);
                world.playSound(back, "minecraft:block.note_block.chime", SoundCategory.HOSTILE, 1.2f, 0.6f);
            }
        }
        if (open && tick % PULSE_TICKS == 0) {
            int glow = PULSE[tick / PULSE_TICKS % PULSE.length];
            world.spawnParticle(Particle.GLOW, back, glow, 0.25, 0.3, 0.25, 0);
            world.spawnParticle(Particle.END_ROD, above, 0, 0, 1, 0, 0.08 + 0.02 * glow);
        }
    }

    private void weakPoint() {
        var at = mob.getLocation().add(0, host.height(mob) * 0.6, 0);
        mob.getWorld().spawnParticle(Particle.CRIT, at, 14, 0.3, 0.3, 0.3, 0.3);
    }

    private void riposte(Player shooter) {
        var world = mob.getWorld();
        var at = mob.getLocation().add(0, host.height(mob) * 0.6, 0);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        world.spawnParticle(Particle.CRIT, at, 60, 0.6, 0.6, 0.6, 0.6);
        world.spawnParticle(spec.style().particle(), at, 40, 0.6, 0.6, 0.6, 0.1);
        world.playSound(at, "minecraft:item.mace.smash_ground_heavy", SoundCategory.HOSTILE, 2, 0.6f);
        world.playSound(at, "minecraft:entity.player.attack.crit", SoundCategory.HOSTILE, 2, 0.5f);
        trace(() -> "riposte by " + shooter.getName());
    }

    private Vector facing() {
        return Geometry.facing(mob.getBodyYaw());
    }

    private String barKey() {
        return "boss." + key + ".phase-" + phase + ".bar";
    }

    private double roll() {
        return ThreadLocalRandom.current().nextDouble();
    }

    private void trace(Supplier<String> line) {
        host.trace(() -> String.format(Locale.ROOT, "%s [%s, stance %.0f]: %s", key, target.map(Player::getName).orElse("-"),
                stance.points(), line.get()));
    }
}
