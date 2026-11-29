package me.blockcraft.zombies.game.boss;

import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * How a boss moves between strings: it circles its target at the distance it stands, hops back for room after a run of
 * strings, or walks up to where its moves reach. The rig's clips only animate it; the boss itself moves on the server.
 */
public final class Footwork {

    /**
     * After a string it circles its target sideways at {@code strafeSpeed} blocks a tick for {@code strafeTicks}; after
     * {@code backstepAfter} strings in a row (0 never) it hops back at {@code backstepSpeed} instead, over
     * {@code backstepTicks}. It walks at {@code walkSpeed} times its own speed. A target beyond {@code far} for
     * {@code farTicks} makes it close the gap with one of {@code gapClosers}. The clips play on a rig.
     */
    public record Rules(Span strafeTicks, double strafeSpeed, int backstepAfter, int backstepTicks, double backstepSpeed,
                        double walkSpeed, double far, int farTicks, List<String> gapClosers, Optional<String> strafeLeft,
                        Optional<String> strafeRight, Optional<String> backstep) {

        public Rules {
            gapClosers = List.copyOf(gapClosers);
        }
    }

    enum Pace { STAND, WALK, LEFT, RIGHT, BACK }

    private static final int WALK_TICKS = 10;
    private static final double TURN = 12;
    /** When in its clip the backstep leaves the floor. */
    private static final int HOP_TICK = 5;
    private static final double HOP_LIFT = 0.32;
    private static final double HOP_ROOM = 3;
    private static final double LOOKAHEAD = 1.2;
    /** How hard it steers back to the distance it began circling at. */
    private static final double PULL = 0.15;

    private final BossHost host;
    private final Mob mob;
    private final Rules rules;
    private final double pause;
    private Pace pace = Pace.STAND;
    private int since;
    private int until;
    private double keep;
    private boolean turned;
    private Optional<String> looping = Optional.empty();

    /** {@code pause} shortens or stretches its circling between strings. */
    Footwork(BossHost host, Mob mob, Rules rules, double pause) {
        this.host = host;
        this.mob = mob;
        this.rules = rules;
        this.pause = pause;
    }

    Pace pace() {
        return pace;
    }

    boolean moving(int tick) {
        return (pace == Pace.LEFT || pace == Pace.RIGHT || pace == Pace.BACK) && tick < until;
    }

    /** After {@code strings} strings in a row it hops back, else it circles {@code target}; which it did. */
    Pace after(int strings, int tick, Optional<Player> target, RandomGenerator random) {
        stop();
        var prey = target.filter(player -> player.getWorld().equals(mob.getWorld()));
        if (prey.isEmpty()) {
            return pace;
        }
        var here = mob.getLocation();
        var back = Geometry.facing(mob.getBodyYaw()).multiply(-1);
        if (rules.backstepAfter() > 0 && strings >= rules.backstepAfter() && room(here, back, HOP_ROOM)) {
            pace = Pace.BACK;
            since = tick;
            until = tick + rules.backstepTicks();
            mob.setAware(false);
            rules.backstep().ifPresent(clip -> host.play(mob, clip, 1));
            return pace;
        }
        keep = Geometry.flat(here.toVector(), prey.get().getLocation().toVector());
        turned = false;
        since = tick;
        until = tick + (int) Math.round(rules.strafeTicks().roll(random.nextDouble()) * pause);
        mob.setAware(false);
        side(random.nextBoolean() ? Pace.LEFT : Pace.RIGHT);
        return pace;
    }

    void step(int tick, Optional<Player> target) {
        switch (pace) {
            case LEFT, RIGHT -> strafe(target);
            case BACK -> {
                if (tick == since + HOP_TICK) {
                    mob.setVelocity(Geometry.facing(mob.getBodyYaw()).multiply(-rules.backstepSpeed()).setY(HOP_LIFT));
                }
            }
            case STAND, WALK -> { }
        }
    }

    /** Walks towards {@code goal}, finding the way again every half second. */
    void walk(Location goal, int tick) {
        if (pace != Pace.WALK) {
            stopLoop();
            pace = Pace.WALK;
            since = tick;
            mob.setAware(true);
        }
        if ((tick - since) % WALK_TICKS == 0) {
            host.walk(mob, goal, rules.walkSpeed());
        }
    }

    void stop() {
        stopLoop();
        if (pace == Pace.WALK && mob.isValid()) {
            mob.getPathfinder().stopPathfinding();
        }
        pace = Pace.STAND;
        if (mob.isValid()) {
            mob.setAware(true);
        }
    }

    private void strafe(Optional<Player> target) {
        var prey = target.filter(host::fighting).filter(player -> player.getWorld().equals(mob.getWorld()));
        if (prey.isEmpty()) {
            stop();
            return;
        }
        var here = mob.getLocation();
        var toward = prey.get().getLocation().toVector().subtract(here.toVector()).setY(0);
        double distance = toward.length();
        if (distance < 0.1) {
            return;
        }
        toward.multiply(1 / distance);
        var side = pace == Pace.LEFT ? new Vector(toward.getZ(), 0, -toward.getX()) : new Vector(-toward.getZ(), 0, toward.getX());
        double pull = Math.clamp((distance - keep) * PULL, -rules.strafeSpeed(), rules.strafeSpeed());
        var step = side.multiply(rules.strafeSpeed()).add(toward.clone().multiply(pull));
        if (!room(here, step, LOOKAHEAD)) {
            if (turned) {
                stop();
            } else {
                turned = true;
                side(pace == Pace.LEFT ? Pace.RIGHT : Pace.LEFT);
            }
            return;
        }
        mob.setVelocity(step.setY(Math.min(0, mob.getVelocity().getY())));
        float yaw = Geometry.turn(mob.getBodyYaw(), Geometry.yaw(toward), TURN);
        mob.setRotation(yaw, 0);
        mob.setBodyYaw(yaw);
    }

    private void side(Pace side) {
        stopLoop();
        pace = side;
        (side == Pace.LEFT ? rules.strafeLeft() : rules.strafeRight()).ifPresent(clip -> {
            host.loop(mob, clip, 0);
            looping = Optional.of(clip);
        });
    }

    /** Whether open floor fighters may enter lies {@code distance} past its body along {@code direction}, with ground beneath. */
    private boolean room(Location here, Vector direction, double distance) {
        var unit = direction.clone().setY(0);
        if (unit.lengthSquared() == 0) {
            return true;
        }
        unit.normalize();
        var ahead = here.clone().add(unit.clone().multiply(mob.getWidth() / 2 + distance));
        var below = ahead.clone().subtract(0, 1, 0).getBlock();
        return host.open(ahead.clone().add(0, 0.5, 0)) && ahead.getBlock().isPassable()
                && (!below.isPassable() || !below.getRelative(0, -1, 0).isPassable())
                && !mob.getWorld().hasCollisionsIn(mob.getBoundingBox().shift(unit.multiply(0.5)).expand(0, -0.4, 0));
    }

    private void stopLoop() {
        looping.ifPresent(clip -> host.stop(mob, clip));
        looping = Optional.empty();
    }
}
