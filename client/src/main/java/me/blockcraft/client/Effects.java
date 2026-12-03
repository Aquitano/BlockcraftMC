package me.blockcraft.client;

import com.mojang.math.Transformation;
import me.blockcraft.client.protocol.Spread;
import me.blockcraft.client.protocol.ToClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleTypes;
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
 * kicking back into its firing pose and the bolt, drawn as the same model in the same colour others see. The bolt is an item display that
 * only this client has, moved each tick and drawn between ticks where it is by then. It flies from the muzzle onto the
 * line from the eyes that the server's bolt takes, and stops at the first block or living thing that line meets, or
 * sooner where the server says its bolt stopped: fighters show here as bodies of displays, and targets not at all.
 */
public final class Effects {

    /** The bolt leaves the muzzle and has joined the line from the eyes after this many blocks. */
    private static final double CONVERGE_BLOCKS = 6;
    /**
     * Where the bolt and its trail first show. Seen end-on from closer, the model covers the crosshair; a bolt that
     * lands nearer shows only its impact.
     */
    private static final double VISUAL_LEAD = 4;
    private static final double HIT_MARGIN = 0.1;
    private static final int SPARKS = 4;
    private static final float SHOT_SHIFT = 0.06f;
    /** How long the gun takes to come back from its kick, as the server's firing pose lasts for everyone else. */
    private static final int KICK_TICKS = 3;
    private static final double MUZZLE_AHEAD = 0.8;
    private static final double MUZZLE_SIDE = 0.2;
    private static final double MUZZLE_DROP = 0.2;
    private static final Brightness LIT = new Brightness(15, 15);
    /** Entities only this client has count down from here, clear of the ids a server hands out. */
    private static final int FIRST_ID = -1_000_000;

    /** A shot as drawn: a bolt in flight or a hitscan shot's beam, either one display this client alone has. */
    static final class Bolt {

        private final int sequence;
        private final Display.ItemDisplay display;
        private final Vec3 eye;
        private final Vec3 direction;
        private final Vec3 offset;
        private final double speed;
        private double range;
        private final ToClient.Look look;
        private final int colour;
        private final int beamTicks;
        private float stretch;
        private double flown;
        private double nextDot = VISUAL_LEAD;
        private int age;
        private boolean landed;

        private Bolt(int sequence, Display.ItemDisplay display, Vec3 eye, Vec3 direction, Vec3 offset, double speed, double range,
                     ToClient.Look look, int colour, int beamTicks) {
            this.sequence = sequence;
            this.display = display;
            this.eye = eye;
            this.direction = direction;
            this.offset = offset;
            this.speed = speed;
            this.range = range;
            this.look = look;
            this.colour = colour;
            this.beamTicks = beamTicks;
        }

        private boolean beam() {
            return beamTicks > 0;
        }

        private Vec3 drawnAt(double along) {
            return eye.add(direction.scale(along)).add(offset.scale(Math.max(0, 1 - along / CONVERGE_BLOCKS)));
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
        flash(level, life, muzzle, weapon.report().flash(), look.flashTicks());
        var offset = muzzle.subtract(eye);
        if (weapon.hitscan()) {
            double reach = reach(level, player, eye, direction, weapon.range()).orElse(weapon.range());
            var beam = new Bolt(sequence, display(level, bolt(life), muzzle, direction, new Vector3f()), eye, direction, offset, 0,
                    reach, look, life.boltColour(), Math.max(1, look.beamTicks()));
            lay(beam);
            bolts.add(beam);
            return Optional.of(beam);
        }
        var shown = eye.add(direction.scale(VISUAL_LEAD)).add(offset.scale(Math.max(0, 1 - VISUAL_LEAD / CONVERGE_BLOCKS)));
        var display = display(level, bolt(life), shown, direction, new Vector3f(look.boltWidth(), look.boltWidth(), look.boltLength()));
        var bolt = new Bolt(sequence, display, eye, direction, offset, weapon.speed(), weapon.range(), look, life.boltColour(), 0);
        bolts.add(bolt);
        return Optional.of(bolt);
    }

    /** A shot the server refused: its bolt goes. */
    void cancel(Bolt bolt) {
        remove(bolt.display);
        bolts.remove(bolt);
    }

    /**
     * The server's bolt for the shot numbered {@code sequence} stopped {@code distance} blocks out: a beam is laid shorter,
     * a bolt short of there flies on only that far, and one already past it goes.
     */
    void stop(int sequence, double distance) {
        bolts.removeIf(bolt -> {
            if (bolt.sequence != sequence || distance >= bolt.range) {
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
        var from = bolt.eye.add(bolt.direction.scale(bolt.flown));
        var hit = reach(level, player, from, bolt.direction, step);
        double moved = hit.orElse(step);
        trail(level, bolt, moved);
        bolt.flown += moved;
        var at = bolt.drawnAt(bolt.flown);
        if (hit.isPresent() && blockAt(level, player, from, bolt.direction, moved)) {
            sparks(level, at);
        }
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
        var line = beam.eye.add(beam.direction.scale(beam.range)).subtract(muzzle);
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

    /** How far along {@code direction} from {@code from} the first block or other living thing within {@code length} is. */
    private static Optional<Double> reach(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 direction, double length) {
        var to = from.add(direction.scale(length));
        var block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(level, player, from, end, new AABB(from, end).inflate(1),
                Effects::inTheWay, (float) HIT_MARGIN);
        if (entity != null) {
            return Optional.of(entity.getLocation().distanceTo(from));
        }
        return block.getType() == HitResult.Type.MISS ? Optional.empty() : Optional.of(block.getLocation().distanceTo(from));
    }

    private static boolean blockAt(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 direction, double length) {
        var to = from.add(direction.scale(length + HIT_MARGIN));
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType()
                != HitResult.Type.MISS;
    }

    private static boolean inTheWay(Entity entity) {
        var player = Minecraft.getInstance().player;
        return entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && entity.isPickable()
                && player != null && !entity.isAlliedTo(player);
    }

    private void trail(ClientLevel level, Bolt bolt, double moved) {
        var dust = new DustColorTransitionOptions(0xFFFFFF, bolt.colour, bolt.look.trailSize());
        double along = bolt.nextDot;
        for (; along < bolt.flown + moved; along += Math.max(0.1, bolt.look.trailStep())) {
            if (along >= bolt.flown) {
                var point = bolt.drawnAt(along);
                level.addParticle(dust, true, true, point.x, point.y, point.z, 0, 0, 0);
            }
        }
        bolt.nextDot = along;
    }

    private static void sparks(ClientLevel level, Vec3 at) {
        var random = ThreadLocalRandom.current();
        for (int spark = 0; spark < SPARKS; spark++) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, random.nextDouble(-0.1, 0.1),
                    random.nextDouble(0, 0.12), random.nextDouble(-0.1, 0.1));
        }
    }

    private void flash(ClientLevel level, ToClient.Life life, Vec3 at, float scale, int flashTicks) {
        if (scale <= 0) {
            return;
        }
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL, Identifier.parse(life.flashModel()));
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

    private static ItemStack bolt(ToClient.Life life) {
        var stack = new ItemStack(Items.END_ROD);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(life.boltModel()), List.of()));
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
