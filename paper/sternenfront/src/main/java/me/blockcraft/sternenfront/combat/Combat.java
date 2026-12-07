package me.blockcraft.sternenfront.combat;

import me.blockcraft.api.scenery.FurnitureSolids;
import me.blockcraft.sternenfront.game.SoundCue;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import me.blockcraft.sternenfront.game.SternenfrontItem;
import me.blockcraft.api.item.HotbarItem;
import me.blockcraft.sternenfront.hero.Hero;
import me.blockcraft.sternenfront.hero.Sabers;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class Combat {

    private static final float GUARD_VOLUME = 0.4f;
    private static final float SWING_VOLUME = 0.8f;
    private static final double SWING_PITCH_SPREAD = 0.06;
    private static final double BLADE_BELOW_EYE = 0.3;
    private static final int GUARD_AFTER_CLICK_TICKS = 3;
    private static final int SWING_HELD_TICKS = 3;
    private static final int HUD_REFRESH_TICKS = 4;
    /**
     * A lunge ends before the ground under the middle of the feet drops further than a standing player falls in a tick,
     * where the client would leave the ground and slide on under air drag.
     */
    private static final double LUNGE_DROP = -Lunge.RESTING_FALL;
    private static final double LUNGE_FOOT = 0.1;
    /** Lifts the body off the ground it stands on, so a step along it does not count the ground as in the way. */
    private static final double LUNGE_LIFT = 0.05;
    private static final double LUNGE_CLEARANCE = 0.05;
    private static final double KNEE = 0.5;

    private static final class State {
        private final Guard guard;
        private long nextSwing;
        private boolean swingHeld;
        private SaberSweep sweep;
        private boolean reverseSwing;
        private boolean lungeDue;
        private long raiseUntil;
        private boolean guarding;
        private long leapUntil;
        private int leapTicks;
        private boolean jumping;
        private boolean jumped;
        private boolean leaped;
        private Location hurtFrom;
        private long hurtUntil;

        private State(CombatConfig config) {
            guard = new Guard(config);
        }
    }

    private final SternenfrontGame game;
    private final CombatConfig config;
    private final CombatHud hud;
    private final Map<UUID, State> states = new HashMap<>();

    public Combat(SternenfrontGame game, CombatConfig config) {
        this.game = game;
        this.config = config;
        hud = new CombatHud(game);
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), ignored -> new State(config));
    }

    public CombatConfig config() {
        return config;
    }

    public void damaged(Player player, Location source) {
        if (source != null && player.getWorld().equals(source.getWorld())) {
            var state = state(player);
            state.hurtFrom = source.clone();
            state.hurtUntil = game.tick() + config.damageIndicatorTicks();
            game.feedback().refresh(player);
        }
    }

    public int hurtTicks(Player player) {
        return (int) Math.max(0, state(player).hurtUntil - game.tick());
    }

    public Optional<DamageDirection> damageDirection(Player player) {
        var state = state(player);
        if (state.hurtFrom == null || game.tick() >= state.hurtUntil || !state.hurtFrom.getWorld().equals(player.getWorld())) {
            return Optional.empty();
        }
        return DamageDirection.from(player.getEyeLocation().getDirection(), state.hurtFrom.toVector().subtract(player.getLocation().toVector()));
    }

    public int leapCooldown(Player player) {
        return (int) Math.max(0, state(player).leapUntil - game.tick());
    }

    public void startLeapCooldown(Player player, int ticks) {
        var state = state(player);
        state.leapUntil = game.tick() + ticks;
        state.leapTicks = ticks;
    }

    /** How long the last leap's cooldown was in all. */
    public int leapTicks(Player player) {
        return state(player).leapTicks;
    }

    public static boolean holdsBlade(Player player) {
        var item = player.getInventory().getItemInMainHand();
        return Sabers.isLit(item) || HotbarItem.of(item, SternenfrontItem.class).filter(SternenfrontItem.BLADE::equals).isPresent();
    }

    /** A bladed hero out of any vehicle with the blade in hand, whether or not they are on the field. */
    private boolean wieldsBlade(Player player) {
        return holdsBlade(player) && !player.isInsideVehicle() && game.heroOf(player).filter(Hero::bladed).isPresent();
    }

    public void raise(Player player) {
        if (game.onField(player) && wieldsBlade(player)) {
            var state = state(player);
            state.sweep = null;
            state.swingHeld = false;
            state.lungeDue = false;
            state.raiseUntil = game.tick() + GUARD_AFTER_CLICK_TICKS;
            state.guard.tick(game.tick(), true);
            player.startUsingItem(EquipmentSlot.HAND);
        }
    }

    public void tick(Player player) {
        var state = state(player);
        if (state.lungeDue) {
            state.lungeDue = false;
            if (wieldsBlade(player)) {
                lunge(player);
            }
        }
        if (state.swingHeld && game.tick() >= state.nextSwing) {
            state.swingHeld = false;
            swing(player);
        }
        advanceSweep(player, state);
        if (player.isInsideVehicle()) {
            state.guard.tick(game.tick(), false);
            state.guarding = false;
            return;
        }
        boolean blade = wieldsBlade(player);
        boolean holding = blade && (game.tick() < state.raiseUntil
                || player.isHandRaised() && player.getHandRaised() == EquipmentSlot.HAND);
        state.guard.tick(game.tick(), holding);
        if (holding && !state.guarding) {
            SoundCue.SABER_GUARD.playOn(player, GUARD_VOLUME, 1f, game::drawnAs);
        }
        state.guarding = holding;
        boolean jumping = player.getCurrentInput().isJump();
        // Player deprecates isOnGround as client-reported; through Entity it is the same call without the warning.
        Entity body = player;
        if (body.isOnGround()) {
            state.jumped = false;
            state.leaped = false;
        }
        if (jumping && !state.jumping) {
            if (state.jumped && !state.leaped && blade) {
                game.leap(player);
                state.leaped = true;
            }
            state.jumped = true;
        }
        state.jumping = jumping;
        // The vent window is timed against the meter, so the meter keeps up with every tick while one is open.
        if (game.tick() % HUD_REFRESH_TICKS == 0 || game.fighter(player).heat().window(game.tick()).isPresent()) {
            hud.show(player, state.guard);
        }
    }

    /** Empty for anyone but a bladed hero on the field; a swing shows over a guard, and a guard over a cast. */
    public Optional<Stance> stance(Player player) {
        if (!game.onField(player) || player.isInsideVehicle() || game.heroOf(player).filter(Hero::bladed).isEmpty()) {
            return Optional.empty();
        }
        var state = state(player);
        if (state.sweep != null) {
            return Optional.of(state.sweep.stance(game.tick()));
        }
        return Optional.of(state.guarding ? Stance.Still.GUARD : game.heroes().powers().gesture(player).orElse(Stance.Still.READY));
    }

    public Guard.Result block(Player player, Vector incoming, double damage) {
        return block(player, incoming, damage, SoundCue.SABER_DEFLECT);
    }

    private Guard.Result block(Player player, Vector incoming, double damage, SoundCue contact) {
        var state = state(player);
        if (!holdsBlade(player) || player.getEyeLocation().getDirection().dot(incoming.clone().multiply(-1)) < 0.2) {
            return Guard.Result.NONE;
        }
        var result = state.guard.hit(game.tick(), damage);
        if (result == Guard.Result.BROKEN) {
            player.clearActiveItem();
            player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, 0.8f, 1);
            game.feedback().notice(player, game.messages(player).get("combat.guard-broken"));
        } else if (result != Guard.Result.NONE) {
            game.deflected(player, player.getEyeLocation(), contact);
        }
        return result;
    }

    public void swing(Player player) {
        if (!game.onField(player) || !wieldsBlade(player)) {
            return;
        }
        var state = state(player);
        if (game.tick() < state.nextSwing) {
            state.swingHeld |= state.nextSwing - game.tick() <= SWING_HELD_TICKS;
            return;
        }
        state.swingHeld = false;
        state.nextSwing = game.tick() + config.swingTicks();
        state.raiseUntil = 0;
        player.clearActiveItem();
        state.guard.tick(game.tick(), false);
        game.endProtection(player);
        SoundCue.SABER_SWING.playOn(player, SWING_VOLUME,
                1 + (float) ThreadLocalRandom.current().nextDouble(-SWING_PITCH_SPREAD, SWING_PITCH_SPREAD), game::drawnAs);
        var hero = game.heroOf(player).orElseThrow();
        double damage = hero == Hero.CHAMPION
                ? game.config().relic().damage() : game.heroes().config().saber().damage();
        state.sweep = new SaberSweep(bladeHeight(player), game.heroes().sabers().colour(player, hero),
                damage, config.meleeRange(), config.meleeAngle(), config.sweepTicks(), game.tick(), state.reverseSwing);
        state.reverseSwing = !state.reverseSwing;
        // A client sends its swing before that tick's movement, so a hero who jumps as they swing still stands here.
        state.lungeDue = true;
        advanceSweep(player, state);
    }

    /**
     * Carries a grounded hero up to {@code heroes.saber.lunge} along their heading, short of walls, bodies and drops, a
     * tick after the swing. A sprinter already moves faster than the step would, so chained swings never outpace a
     * sprint.
     */
    private void lunge(Player player) {
        double distance = game.heroes().config().saber().lunge();
        Entity body = player;
        var facing = player.getLocation().getDirection().setY(0);
        if (distance <= 0 || !body.isOnGround() || player.isSprinting() || facing.lengthSquared() < 1e-6) {
            return;
        }
        facing.normalize();
        var world = player.getWorld();
        var others = game.targets().stream().filter(target -> !target.equals(player) && target.getWorld().equals(world))
                .map(LivingEntity::getBoundingBox).toList();
        var standing = player.getBoundingBox();
        standing.resize(standing.getMinX(), standing.getMinY() + LUNGE_LIFT, standing.getMinZ(),
                standing.getMaxX(), standing.getMaxY(), standing.getMaxZ());
        double room = Lunge.room(standing, facing, Math.min(distance, furnitureRoom(player, facing, distance)), moved -> {
            var centre = moved.getCenter();
            var footing = new BoundingBox(centre.getX() - LUNGE_FOOT, moved.getMinY() - LUNGE_LIFT - LUNGE_DROP, centre.getZ() - LUNGE_FOOT,
                    centre.getX() + LUNGE_FOOT, moved.getMinY() - LUNGE_LIFT, centre.getZ() + LUNGE_FOOT);
            return !world.hasCollisionsIn(moved) && world.hasCollisionsIn(footing) && others.stream().noneMatch(moved::overlaps);
        });
        if (room <= 0) {
            return;
        }
        var feet = player.getLocation();
        var ground = world.getBlockAt(feet.getBlockX(), (int) Math.floor(feet.getY() - 0.5000001), feet.getBlockZ());
        player.setVelocity(Lunge.velocity(facing, room, ground.getType().getSlipperiness()));
    }

    /** How far ahead the body has before a furniture collider, which is an entity rather than a block. */
    private double furnitureRoom(Player player, Vector facing, double distance) {
        double half = player.getWidth() / 2;
        double room = distance;
        for (double height : new double[] {KNEE, player.getHeight() - KNEE}) {
            var from = player.getLocation().add(0, height, 0);
            var hit = FurnitureSolids.rayTrace(from, facing, distance + half);
            if (hit != null) {
                room = Math.min(room, hit.getHitPosition().distance(from.toVector()) - half - LUNGE_CLEARANCE);
            }
        }
        return room;
    }

    private void advanceSweep(Player player, State state) {
        var slash = state.sweep;
        if (slash == null) {
            return;
        }
        var origin = slash.origin(bladeHeight(player));
        if (!game.onField(player) || !wieldsBlade(player)) {
            state.sweep = null;
            return;
        }
        var trailStart = slash.trailStart();
        var rays = slash.advance(game.tick());
        if (rays.isEmpty()) {
            return;
        }
        var faction = game.factionOf(player).orElseThrow();
        var targets = game.targets().stream().filter(target -> game.hittable(faction, target))
                .filter(target -> !game.isProtected(target) && target.getWorld().equals(origin.getWorld())).toList();
        var trail = new ArrayList<SaberCrescent.Sample>();
        trailStart.ifPresent(direction -> trail.add(bladeSample(origin, direction, wallAhead(origin, direction))));
        for (var direction : rays) {
            var wall = wallAhead(origin, direction);
            var sample = bladeSample(origin, direction, wall);
            trail.add(sample);
            for (var target : targets) {
                if (CombatArc.hits(origin.toVector(), direction, target.getBoundingBox(), sample.reach())
                        && slash.contact(target.getUniqueId())) {
                    strike(player, target, slash.damage());
                }
            }
            if (wall != null) {
                game.effects().saberStrike(player, wall, sweep(origin), slash.colour());
            }
        }
        game.effects().saberSweep(origin, trail, slash.colour());
        if (slash.finished()) {
            state.sweep = null;
        }
    }

    private static Location bladeHeight(Player player) {
        return player.getEyeLocation().subtract(0, BLADE_BELOW_EYE, 0);
    }

    private RayTraceResult wallAhead(Location origin, Vector direction) {
        return FurnitureSolids.rayTrace(origin, direction, config.meleeRange());
    }

    private SaberCrescent.Sample bladeSample(Location origin, Vector direction, RayTraceResult wall) {
        double reach = wall == null ? config.meleeRange() : Math.max(0, wall.getHitPosition().distance(origin.toVector()) - 0.04);
        return new SaberCrescent.Sample(direction, reach);
    }

    private void strike(Player player, LivingEntity target, double damage) {
        double amount = damage;
        if (target instanceof Player defender) {
            var result = block(defender, target.getLocation().toVector().subtract(player.getLocation().toVector()).normalize(),
                    damage, SoundCue.SABER_CLASH);
            amount *= switch (result) {
                case PARRY -> 0;
                case BLOCK -> game.heroes().config().saber().blockedShare();
                case NONE, BROKEN -> 1;
            };
        }
        if (amount > 0 && game.strike(player, target, amount, DamageType.MAGIC)) {
            SoundCue.SABER_HIT.play(BattleEffects.chest(target), 0.8f);
            game.bots().hit(target, false, game.tick());
        }
    }

    /** A swing crosses the view from side to side, whichever way the player looks up or down. */
    private static Vector sweep(Location eye) {
        double yaw = Math.toRadians(eye.getYaw());
        return new Vector(Math.cos(yaw), 0, Math.sin(yaw));
    }

    public void forget(Player player) {
        states.remove(player.getUniqueId());
        hud.forget(player);
        player.clearActiveItem();
    }

    public void clear() {
        states.clear();
        hud.clear();
    }
}
