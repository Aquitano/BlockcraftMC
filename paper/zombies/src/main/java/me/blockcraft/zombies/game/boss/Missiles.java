package me.blockcraft.zombies.game.boss;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * What a boss throws and leaves behind: orbs in flight, which a shot pops, rubble falling onto its zone, and burning
 * ground. Each ends on its own, and all of it with the fight. Orbs and rubble are item displays, which replays record.
 */
final class Missiles {

    private static final double ORB_RADIUS = 0.7;
    private static final double ORB_TOUCH = 1.1;
    private static final double BODY = 1;
    private static final double ORB_LIFT = 0.3;
    private static final int PULSE_TICKS = 20;
    private static final double RUBBLE_HEIGHT = 9;
    private static final float RUBBLE_SCALE = 1.3f;
    private static final Material RUBBLE = Material.COBBLED_DEEPSLATE;

    private static final class Orb {
        final ItemDisplay display;
        final Move move;
        final Move.Shape.Projectile shape;
        final Vector from;
        final Vector aim;
        final Vector to;
        final int ticks;
        final int phase;
        Vector position;
        int age;

        Orb(ItemDisplay display, Move move, Move.Shape.Projectile shape, Vector from, Vector aim, int phase) {
            this.display = display;
            this.move = move;
            this.shape = shape;
            this.from = from;
            this.aim = aim;
            this.to = aim.clone().add(new Vector(0, ORB_LIFT, 0));
            this.ticks = Math.max(1, (int) Math.ceil(from.distance(to) / shape.speed()));
            this.phase = phase;
            this.position = from.clone();
        }
    }

    private record Rubble(ItemDisplay display, Swing swing, Move.Shape.Debris shape, Vector center, int start, int lands) { }

    private record Burning(Vector center, double radius, double damage, int until) { }

    private final Hits hits;
    private final Telegraph telegraph;
    private final BossSpec.Style style;
    private final List<Orb> orbs = new ArrayList<>();
    private final List<Rubble> rubble = new ArrayList<>();
    private final List<Burning> burning = new ArrayList<>();
    private boolean cleared;

    Missiles(Hits hits, Telegraph telegraph, BossSpec.Style style) {
        this.hits = hits;
        this.telegraph = telegraph;
        this.style = style;
    }

    /** Throws an orb from {@code from} onto {@code aim}; in a phase of its hazard, it leaves burning ground. */
    void lob(Move move, Move.Shape.Projectile shape, Location from, Vector aim, int phase) {
        var world = from.getWorld();
        world.playSound(from, "minecraft:entity.blaze.shoot", SoundCategory.HOSTILE, 1.6f, 0.6f);
        var display = world.spawn(from, ItemDisplay.class, shown -> {
            shown.setPersistent(false);
            shown.setItemStack(ItemStack.of(shape.item()));
            shown.setBillboard(Display.Billboard.CENTER);
            shown.setTeleportDuration(1);
            shown.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(shape.scale()), new AxisAngle4f()));
        });
        orbs.add(new Orb(display, move, shape, from.toVector(), aim.clone(), phase));
    }

    /** Rubble that lands on {@code center} at {@code lands}, hurting whoever {@code swing} has not hurt yet. */
    void drop(Swing swing, Move.Shape.Debris shape, Vector center, int tick, int lands) {
        var world = hits.world();
        var top = center.clone().add(new Vector(0, RUBBLE_HEIGHT, 0)).toLocation(world);
        var spin = (float) ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        var display = world.spawn(top, ItemDisplay.class, shown -> {
            shown.setPersistent(false);
            shown.setItemStack(ItemStack.of(RUBBLE));
            shown.setTeleportDuration(1);
            shown.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(spin, 0.3f, 1, 0.2f), new Vector3f(RUBBLE_SCALE),
                    new AxisAngle4f()));
        });
        rubble.add(new Rubble(display, swing, shape, center.clone(), tick, lands));
    }

    /** Burning ground at {@code center}, if the move leaves it in {@code phase}. */
    void hazard(Move move, Vector center, int phase, int tick) {
        move.hazard().filter(hazard -> phase >= hazard.fromPhase()).ifPresent(hazard -> burning.add(
                new Burning(center.clone(), hazard.radius(), hazard.damage(), tick + hazard.ticks())));
    }

    void tick(int tick, List<Player> fighters) {
        each(orbs, orb -> fly(orb, tick, fighters));
        each(rubble, piece -> fall(piece, tick, fighters));
        each(burning, zone -> smoulder(zone, tick, fighters));
    }

    /** How far along a shot in {@code direction} first meets one of the orbs, if within {@code reach}. */
    OptionalDouble along(Vector eye, Vector direction, double reach) {
        return nearest(eye, direction, reach).map(orb -> Geometry.rayToBall(eye, direction, reach, orb.position, ORB_RADIUS))
                .orElse(OptionalDouble.empty());
    }

    /** Pops the first orb a shot along {@code direction} meets within {@code reach}; how far along it was. */
    OptionalDouble intercept(Vector eye, Vector direction, double reach) {
        var found = nearest(eye, direction, reach);
        if (found.isEmpty()) {
            return OptionalDouble.empty();
        }
        var orb = found.get();
        double distance = Geometry.rayToBall(eye, direction, reach, orb.position, ORB_RADIUS).orElse(reach);
        var world = hits.world();
        var at = orb.position;
        world.spawnParticle(Particle.POOF, at.getX(), at.getY(), at.getZ(), 12, 0.2, 0.2, 0.2, 0.05);
        world.spawnParticle(style.particle(), at.getX(), at.getY(), at.getZ(), 10, 0.2, 0.2, 0.2, 0.03);
        world.playSound(at.toLocation(world), "minecraft:block.glass.break", SoundCategory.HOSTILE, 1, 1.4f);
        orb.display.remove();
        orbs.remove(orb);
        return OptionalDouble.of(distance);
    }

    void clear() {
        cleared = true;
        orbs.forEach(orb -> orb.display.remove());
        rubble.forEach(each -> each.display().remove());
        orbs.clear();
        rubble.clear();
        burning.clear();
    }

    /** Runs through a copy of {@code list}, since a hit that ends the round clears it, and drops each that {@code ended}. */
    private <T> void each(List<T> list, Predicate<T> ended) {
        for (var each : List.copyOf(list)) {
            if (cleared) {
                return;
            }
            if (ended.test(each)) {
                list.remove(each);
            }
        }
    }

    private Optional<Orb> nearest(Vector eye, Vector direction, double reach) {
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

    /** Moves an orb on along its arc; whether it burst or vanished. */
    private boolean fly(Orb orb, int tick, List<Player> fighters) {
        if (!orb.display.isValid()) {
            return true;
        }
        var world = hits.world();
        orb.age++;
        orb.position = Geometry.arc(orb.from, orb.to, orb.shape.arc(), Math.min(1, orb.age / (double) orb.ticks));
        var at = orb.position;
        boolean arrived = orb.age >= orb.ticks;
        boolean wall = !world.getBlockAt(at.getBlockX(), at.getBlockY(), at.getBlockZ()).isPassable();
        boolean touched = fighters.stream().anyMatch(fighter ->
                fighter.getLocation().toVector().add(new Vector(0, BODY, 0)).distanceSquared(at) <= ORB_TOUCH * ORB_TOUCH);
        if (arrived || wall || touched) {
            var center = arrived ? orb.aim : at;
            orb.display.remove();
            hits.impact(center, orb.shape.radius());
            for (var fighter : fighters) {
                var feet = fighter.getLocation().toVector();
                if (Geometry.inCircle(center, orb.shape.radius(), feet)) {
                    hits.wound(fighter, orb.move, feet.subtract(center));
                }
            }
            hazard(orb.move, center, orb.phase, tick);
            return true;
        }
        orb.display.teleport(at.toLocation(world));
        world.spawnParticle(style.particle(), at.getX(), at.getY(), at.getZ(), 2, 0.1, 0.1, 0.1, 0.01);
        if (tick % 2 == 0) {
            telegraph.ring(world, orb.aim, orb.shape.radius());
        }
        return false;
    }

    /** Brings rubble down onto its circle; whether it landed. */
    private boolean fall(Rubble each, int tick, List<Player> fighters) {
        var world = hits.world();
        var center = each.center();
        double progress = Math.clamp((tick - each.start()) / (double) Math.max(1, each.lands() - each.start()), 0, 1);
        if (tick % 2 == 0) {
            telegraph.circle(world, center, each.shape().radius(), progress);
        }
        if (tick < each.lands()) {
            if (each.display().isValid()) {
                each.display().teleport(center.clone().add(new Vector(0, RUBBLE_HEIGHT * (1 - progress * progress), 0)).toLocation(world));
            }
            return false;
        }
        each.display().remove();
        double radius = each.shape().radius();
        world.spawnParticle(Particle.BLOCK, center.getX(), center.getY() + 0.3, center.getZ(), 40, radius / 2, 0.3, radius / 2,
                RUBBLE.createBlockData());
        world.playSound(center.toLocation(world), "minecraft:block.deepslate.break", SoundCategory.HOSTILE, 1.6f, 0.5f);
        hits.impact(center, radius);
        hits.circle(each.swing(), center, radius, fighters);
        return true;
    }

    /** Burning ground; whether it went out. */
    private boolean smoulder(Burning zone, int tick, List<Player> fighters) {
        if (tick >= zone.until()) {
            return true;
        }
        var world = hits.world();
        var random = ThreadLocalRandom.current();
        if (tick % 2 == 0) {
            for (int flame = 0; flame < 4; flame++) {
                double angle = random.nextDouble(Math.PI * 2);
                double radius = zone.radius() * Math.sqrt(random.nextDouble());
                world.spawnParticle(style.particle(), zone.center().getX() + Math.cos(angle) * radius, zone.center().getY() + 0.1,
                        zone.center().getZ() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0.01);
            }
        }
        if (tick % 10 == 0) {
            telegraph.ring(world, zone.center(), zone.radius());
        }
        if ((zone.until() - tick) % PULSE_TICKS == 0) {
            for (var fighter : fighters) {
                if (Geometry.inCircle(zone.center(), zone.radius(), fighter.getLocation().toVector())) {
                    hits.hurt(fighter, zone.damage());
                }
            }
        }
        return false;
    }
}
