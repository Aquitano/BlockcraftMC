package me.blockcraft.client;

import com.mojang.math.Transformation;
import me.blockcraft.client.protocol.Spread;
import me.blockcraft.client.protocol.ToClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What the shooter sees and hears of their own shot the moment it leaves: the shot's sound, a muzzle flash, the gun
 * kicking back into its firing pose and the bolt, drawn as the same model in the same colour others see. Every other
 * bolt the server tells of is drawn the same way, with its muzzle flash. A bolt is an item display that only this
 * client has, moved each tick and drawn between ticks where it is by then. It flies from the muzzle onto the line from
 * its start that the server's bolt takes, and stops at the first block that line meets, or sooner where the server says
 * its bolt stopped. The player's own bolt also stops at the first living thing in the way: fighters show here as bodies
 * of displays, and targets not at all.
 */
public final class Effects {

    /** The bolt leaves the muzzle and has joined the line from the eyes after this many blocks. */
    private static final double CONVERGE_BLOCKS = 6;
    /**
     * Where the bolt and its trail first show. Seen end-on from closer, the model covers the crosshair; a bolt that
     * lands nearer shows only its impact.
     */
    private static final double VISUAL_LEAD = 4;
    /** Where the trail of someone else's bolt starts, clear of its shooter's head. */
    private static final double TRAIL_LEAD = 1.4;
    /** A dot of someone else's trail this close to the camera would fill the view, such as a bolt passing the player. */
    private static final double CLEAR_OF_CAMERA = 2.5;
    private static final double HIT_MARGIN = 0.1;
    private static final float SHOT_SHIFT = 0.06f;
    /** How long the gun takes to come back from its kick, as the server's firing pose lasts for everyone else. */
    private static final int KICK_TICKS = 3;
    private static final double MUZZLE_AHEAD = 0.8;
    private static final double MUZZLE_SIDE = 0.2;
    private static final double MUZZLE_DROP = 0.2;
    private static final Brightness LIT = new Brightness(15, 15);
    /** Entities only this client has count down from here, clear of the ids a server hands out. */
    private static final int FIRST_ID = -1_000_000;

    /**
     * A shot as drawn: a bolt in flight or a hitscan shot's beam, either one display this client alone has. {@code key}
     * is what the server's {@code Stopped} names it by. The player's {@code own} bolt trails small glowing dots from
     * where it first shows; anyone else's trails larger dots from near its shooter.
     */
    static final class Bolt {

        private final int key;
        private final boolean own;
        private final Display.ItemDisplay display;
        private final Vec3 start;
        private final Vec3 direction;
        private final Vec3 offset;
        private final double speed;
        private double range;
        private final ToClient.Look look;
        private final int colour;
        private final int beamTicks;
        private float stretch;
        private double flown;
        private double nextDot;
        private int dots;
        private int age;
        private boolean landed;

        private Bolt(int key, boolean own, Display.ItemDisplay display, Vec3 start, Vec3 direction, Vec3 offset, double speed,
                     double range, ToClient.Look look, int colour, int beamTicks) {
            this.key = key;
            this.own = own;
            this.display = display;
            this.start = start;
            this.direction = direction;
            this.offset = offset;
            this.speed = speed;
            this.range = range;
            this.look = look;
            this.colour = colour;
            this.beamTicks = beamTicks;
            nextDot = own ? VISUAL_LEAD : TRAIL_LEAD;
        }

        private boolean beam() {
            return beamTicks > 0;
        }

        private Vec3 drawnAt(double along) {
            return start.add(direction.scale(along)).add(offset.scale(Math.max(0, 1 - along / CONVERGE_BLOCKS)));
        }
    }

    private record Flash(Display.ItemDisplay display, int until) { }

    private final List<Bolt> bolts = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();
    private final Map<InteractionHand, Long> kickedAt = new EnumMap<>(InteractionHand.class);
    private int nextId = FIRST_ID;
    private int ticks;
    private boolean leftNext;

    Optional<Bolt> shoot(Minecraft client, int sequence, ToClient.Weapon weapon, ToClient.Life life, ToClient.Look look,
                         Spread.Direction aimed) {
        var player = client.player;
        var level = client.level;
        if (player == null || level == null) {
            return Optional.empty();
        }
        var hand = weapon.report().alternating() && leftNext ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        leftNext = weapon.report().alternating() && !leftNext;
        kickedAt.put(hand, System.nanoTime());
        // The pack draws a gun on cooldown in its firing pose.
        player.getCooldowns().addCooldown(player.getItemInHand(hand), KICK_TICKS);
        float shift = 1 + (float) ThreadLocalRandom.current().nextDouble(-SHOT_SHIFT, SHOT_SHIFT);
        for (var cue : weapon.report().sounds()) {
            level.playLocalSound(player, SoundEvent.createVariableRangeEvent(Identifier.parse(cue.sound())), SoundSource.PLAYERS,
                    cue.volume(), shift);
        }
        var eye = player.getEyePosition();
        var direction = new Vec3(aimed.x(), aimed.y(), aimed.z());
        var muzzle = muzzle(player, hand);
        flash(level, life.flashModel(), muzzle, weapon.report().flash(), look.flashTicks());
        double range = weapon.hitscan() ? reach(level, player, eye, direction, weapon.range(), true).orElse(weapon.range())
                : weapon.range();
        return Optional.of(launch(level, sequence, true, eye, direction, muzzle.subtract(eye), weapon.speed(), range,
                weapon.hitscan(), look, life.boltModel(), life.boltColour()));
    }

    /**
     * A bolt the server tells of: anyone else's, or the player's own that the server fired. Beyond {@link Tuning#MAX_BOLTS}
     * of them in flight, it is left out.
     */
    void launched(ToClient.Bolt shot, ToClient.Look look) {
        var client = Minecraft.getInstance();
        var player = client.player;
        var level = client.level;
        if (player == null || level == null || bolts.stream().filter(bolt -> bolt.key < 0).count() >= Tuning.MAX_BOLTS) {
            return;
        }
        var start = new Vec3(shot.x(), shot.y(), shot.z());
        var offset = new Vec3(shot.muzzleX(), shot.muzzleY(), shot.muzzleZ());
        flash(level, shot.flashModel(), start.add(offset), shot.flash(), look.flashTicks());
        var bolt = launch(level, shot.id(), shot.shooter() == player.getId(), start,
                new Vec3(shot.dirX(), shot.dirY(), shot.dirZ()).normalize(), offset, shot.speed(), shot.range(), shot.hitscan(), look,
                shot.model(), shot.colour());
        if (bolt.beam()) {
            trail(level, bolt, bolt.range);
        }
    }

    /** A bolt in flight, or a hitscan shot's beam laid at once {@code range} long. */
    private Bolt launch(ClientLevel level, int key, boolean own, Vec3 start, Vec3 direction, Vec3 offset, double speed,
                        double range, boolean hitscan, ToClient.Look look, String model, int colour) {
        if (hitscan) {
            var beam = new Bolt(key, own, display(level, bolt(model, colour), start.add(offset), direction, new Vector3f()), start,
                    direction, offset, 0, range, look, colour, Math.max(1, look.beamTicks()));
            lay(beam);
            bolts.add(beam);
            return beam;
        }
        var shown = start.add(direction.scale(VISUAL_LEAD)).add(offset.scale(Math.max(0, 1 - VISUAL_LEAD / CONVERGE_BLOCKS)));
        var display = display(level, bolt(model, colour), shown, direction,
                new Vector3f(look.boltWidth(), look.boltWidth(), look.boltLength()));
        var bolt = new Bolt(key, own, display, start, direction, offset, speed, range, look, colour, 0);
        bolts.add(bolt);
        return bolt;
    }

    /** A shot the server refused: its bolt goes. */
    void cancel(Bolt bolt) {
        remove(bolt.display);
        bolts.remove(bolt);
    }

    /**
     * The server's bolt keyed {@code key} stopped {@code distance} blocks out: a beam is laid shorter, a bolt short of
     * there flies on only that far, and one already past it goes.
     */
    void stop(int key, double distance) {
        bolts.removeIf(bolt -> {
            if (bolt.key != key || distance >= bolt.range) {
                return false;
            }
            bolt.range = distance;
            if (bolt.beam()) {
                lay(bolt);
                return false;
            }
            if (bolt.flown < distance) {
                return false;
            }
            remove(bolt.display);
            return true;
        });
    }

    /** 1 as {@code hand}'s gun kicks back, easing to 0 over the kick. */
    public float kick(InteractionHand hand) {
        var at = kickedAt.get(hand);
        if (at == null) {
            return 0;
        }
        float ticksSince = (System.nanoTime() - at) / 50_000_000f;
        return Math.clamp(1 - ticksSince / KICK_TICKS, 0, 1);
    }

    void tick(Minecraft client) {
        ticks++;
        var level = client.level;
        var player = client.player;
        bolts.removeIf(bolt -> {
            if (level == null || player == null || bolt.display.level() != level || bolt.landed) {
                remove(bolt.display);
                return true;
            }
            return bolt.beam() ? fade(bolt) : fly(level, player, bolt);
        });
        flashes.removeIf(flash -> {
            boolean over = level == null || flash.display().level() != level || ticks >= flash.until();
            if (over) {
                remove(flash.display());
            }
            return over;
        });
    }

    /** Moves the bolt one tick on; true once it is gone. */
    private boolean fly(ClientLevel level, LocalPlayer player, Bolt bolt) {
        double step = Math.min(bolt.speed, bolt.range - bolt.flown);
        var from = bolt.start.add(bolt.direction.scale(bolt.flown));
        var hit = reach(level, player, from, bolt.direction, step, bolt.own);
        double moved = hit.orElse(step);
        trail(level, bolt, moved);
        bolt.flown += moved;
        boolean over = hit.isPresent() || bolt.flown >= bolt.range;
        if (over && bolt.flown < VISUAL_LEAD) {
            remove(bolt.display);
            return true;
        }
        var drawn = bolt.drawnAt(Math.max(bolt.flown, VISUAL_LEAD));
        bolt.display.setPos(drawn.x, drawn.y, drawn.z);
        bolt.landed = over;
        return false;
    }

    private boolean fade(Bolt bolt) {
        bolt.age++;
        if (bolt.age >= bolt.beamTicks) {
            remove(bolt.display);
            return true;
        }
        bolt.display.setTransformationInterpolationDuration(1);
        shape(bolt);
        return false;
    }

    /** Lays a beam from the muzzle to its range along the line from the eyes, at once. */
    private static void lay(Bolt beam) {
        var muzzle = beam.drawnAt(0);
        var line = beam.start.add(beam.direction.scale(beam.range)).subtract(muzzle);
        beam.stretch = (float) line.length() / beam.look.modelLength();
        place(beam.display, muzzle.add(line.scale(0.5)), line.normalize());
        beam.display.setTransformationInterpolationDuration(0);
        shape(beam);
    }

    /** A beam's length, and its width, which thins to nothing over its ticks. */
    private static void shape(Bolt beam) {
        float width = beam.look.boltWidth() * (1 - beam.age / (float) beam.beamTicks);
        beam.display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(width, width, beam.stretch),
                new Quaternionf().rotationY((float) Math.PI)));
    }

    /**
     * How far along {@code direction} from {@code from} the first block within {@code length} is, or with
     * {@code fighters} the first block or other living thing the player's own shot would meet.
     */
    private static Optional<Double> reach(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 direction, double length,
                                          boolean fighters) {
        var to = from.add(direction.scale(length));
        var block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        var entity = fighters ? ProjectileUtil.getEntityHitResult(level, player, from, end, new AABB(from, end).inflate(1),
                Effects::inTheWay, (float) HIT_MARGIN) : null;
        if (entity != null) {
            return Optional.of(entity.getLocation().distanceTo(from));
        }
        return block.getType() == HitResult.Type.MISS ? Optional.empty() : Optional.of(block.getLocation().distanceTo(from));
    }

    private static boolean inTheWay(Entity entity) {
        var player = Minecraft.getInstance().player;
        return entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && entity.isPickable()
                && player != null && !entity.isAlliedTo(player);
    }

    /**
     * Dots along what the bolt covered this tick, twice as far apart along a beam. Someone else's bolt leaves none within
     * {@link #CLEAR_OF_CAMERA} of the camera, and only every {@code farEvery}th of its dots shows farther off than the
     * game draws dust, so a far player sees a sparse line and a near one a dense line.
     */
    private static void trail(ClientLevel level, Bolt bolt, double moved) {
        ParticleOptions dust = bolt.own ? new DustColorTransitionOptions(0xFFFFFF, bolt.colour, bolt.look.ownTrailSize())
                : new DustParticleOptions(bolt.colour, bolt.look.trailSize());
        var camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        double step = Math.max(0.1, bolt.look.trailStep()) * (bolt.beam() ? 2 : 1);
        double along = bolt.nextDot;
        for (; along < bolt.flown + moved; along += step) {
            if (along < bolt.flown) {
                continue;
            }
            var point = bolt.drawnAt(along);
            if (bolt.own) {
                level.addParticle(dust, true, true, point.x, point.y, point.z, 0, 0, 0);
                continue;
            }
            boolean far = bolt.dots++ % Math.max(1, bolt.look.farEvery()) == 0;
            if (point.distanceToSqr(camera) > CLEAR_OF_CAMERA * CLEAR_OF_CAMERA) {
                level.addParticle(dust, far, false, point.x, point.y, point.z, 0, 0, 0);
            }
        }
        bolt.nextDot = along;
    }

    private void flash(ClientLevel level, String model, Vec3 at, float scale, int flashTicks) {
        var key = Identifier.tryParse(model);
        if (scale <= 0 || key == null) {
            return;
        }
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL, key);
        var display = display(level, stack, at, new Vec3(0, 0, 1), new Vector3f(scale));
        display.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        flashes.add(new Flash(display, ticks + Math.max(1, flashTicks)));
    }

    /** Where the barrel of {@code hand}'s gun ends: ahead of the eyes, to that side and a little low. */
    private static Vec3 muzzle(LocalPlayer player, InteractionHand hand) {
        var look = player.getViewVector(1);
        var side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? Vec3.ZERO : side.normalize().scale(MUZZLE_SIDE);
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        return player.getEyePosition().add(look.scale(MUZZLE_AHEAD)).add(right ? side : side.scale(-1)).add(0, -MUZZLE_DROP, 0);
    }

    private static ItemStack bolt(String model, int colour) {
        var stack = new ItemStack(Items.END_ROD);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(model), List.of(colour)));
        return stack;
    }

    private Display.ItemDisplay display(ClientLevel level, ItemStack look, Vec3 at, Vec3 facing, Vector3f scale) {
        var display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
        display.setId(nextId--);
        display.setItemStack(look);
        display.setBrightnessOverride(LIT);
        display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), scale, new Quaternionf().rotationY((float) Math.PI)));
        place(display, at, facing);
        level.addEntity(display);
        return display;
    }

    private static void place(Display.ItemDisplay display, Vec3 at, Vec3 facing) {
        double flat = Math.sqrt(facing.x * facing.x + facing.z * facing.z);
        display.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(-facing.x, facing.z)),
                (float) Math.toDegrees(Math.atan2(-facing.y, flat)));
        display.setOldPosAndRot();
    }

    private static void remove(Display.ItemDisplay display) {
        if (display.level() instanceof ClientLevel level) {
            level.removeEntity(display.getId(), Entity.RemovalReason.DISCARDED);
        }
    }

    void clear() {
        bolts.forEach(bolt -> remove(bolt.display));
        bolts.clear();
        flashes.forEach(flash -> remove(flash.display()));
        flashes.clear();
        kickedAt.clear();
    }
}
