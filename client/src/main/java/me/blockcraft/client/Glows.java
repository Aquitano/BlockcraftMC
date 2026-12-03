package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import me.blockcraft.client.protocol.ToClient;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clone Wars' light as the mod draws it. Items whose pack model it knows ({@link Glow}) are tagged as their render state
 * is filled and drawn through it: a bolt or beam in place of its model, a lit blade over the pack's. Bolts that land on a
 * block leave sparks and a glowing mark, a bolt meeting a blade flashes in the blade's colour, and a held blade hums.
 */
public final class Glows {

    /** Whatever an item render state can be asked for its tag. */
    public interface Tagged {
        Tag blockcraft$tag();
    }

    /** Which of the mod's glows an item render state draws, in which colour and for whom; nothing when {@code glow} is null. */
    public static final class Tag {
        private @Nullable Glow glow;
        private int colour;
        private @Nullable Entity owner;
        private boolean inView;

        public boolean tagged() {
            return glow != null;
        }

        public void clear() {
            glow = null;
            owner = null;
        }
    }

    /** A bolt nobody has drawn for this long, which should have been removed long before, is forgotten. */
    private static final long FORGET_BOLT_NANOS = 5_000_000_000L;
    private static final long FORGET_BLADE_NANOS = 1_000_000_000L;
    /** A blade's speed counts for its hum only while it is drawn. */
    private static final long SPEED_NANOS = 200_000_000L;
    private static final double LANDING_MARGIN = 0.2;
    /** A beam's end is looked for this far to either side of where it shows. */
    private static final double BEAM_END_PROBE = 0.5;
    private static final double MARK_LIFT = 0.02;
    private static final double SPARK_SPEED = 0.12;
    private static final double DEFLECT_SPARK_SPEED = 0.25;

    private final Map<Entity, BoltLook> bolts = new IdentityHashMap<>();
    private final Map<Entity, BladeLook> blades = new IdentityHashMap<>();
    private final Map<Entity, SaberHum> hums = new IdentityHashMap<>();
    private final Spots marks = new Spots(Tuning.MAX_MARKS, Tuning.MARK_SECONDS, Tuning.MARK_ALPHA);
    private final Spots flashes = new Spots(Tuning.MAX_FLASHES, Tuning.FLASH_SECONDS, Tuning.FLASH_ALPHA);

    /** As {@code stack}'s render state is filled for {@code owner} in {@code context}. */
    public void tag(Tag tag, ItemStack stack, ItemDisplayContext context, @Nullable ItemOwner owner) {
        tag.clear();
        var glow = Glow.of(stack, context);
        if (glow == null || !(owner instanceof Entity entity)) {
            return;
        }
        tag.glow = glow;
        tag.colour = Glow.colour(stack);
        tag.owner = entity;
        tag.inView = context.firstPerson();
    }

    /**
     * As a tagged item is drawn, {@code poseStack} posed as its model is. True when the mod drew it in place of the model,
     * which only a bolt is. In Iris's shadow map a bolt shows nothing and a blade only its model.
     */
    public boolean submit(Tag tag, PoseStack poseStack, SubmitNodeCollector collector) {
        var glow = tag.glow;
        var owner = tag.owner;
        if (glow == null || owner == null) {
            return false;
        }
        if (ShadowPass.now()) {
            return glow == Glow.BOLT;
        }
        var camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        long now = System.nanoTime();
        if (glow == Glow.BOLT) {
            var look = bolts.computeIfAbsent(owner, BoltLook::new);
            look.colour = tag.colour;
            look.seen(poseStack.last(), camera, now);
            collector.submitCustomGeometry(poseStack, Light.TYPE, look);
            return true;
        }
        var look = blades.computeIfAbsent(owner, holder -> new BladeLook());
        look.seen(glow, tag.colour, poseStack.last(), tag.inView, camera, now);
        collector.submitCustomGeometry(poseStack, Light.TYPE, look);
        return false;
    }

    /** The marks and flashes, once a frame with the level's other submissions. */
    void collectSubmits(LevelRenderContext context) {
        if (ShadowPass.now()) {
            return;
        }
        var camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        long now = System.nanoTime();
        submit(context, marks, camera, now);
        submit(context, flashes, camera, now);
    }

    private static void submit(LevelRenderContext context, Spots spots, Vec3 camera, long now) {
        if (spots.showing(camera, now)) {
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), Light.TYPE, spots);
        }
    }

    void tick(Minecraft client) {
        var level = client.level;
        var player = client.player;
        if (level == null || player == null) {
            clear();
            return;
        }
        long now = System.nanoTime();
        bolts.values().removeIf(look -> {
            var display = look.display;
            if (display.isRemoved() || display.level() != level) {
                if (display.level() == level && look.moving() && !Effects.drew(display)) {
                    impact(level, display.position(), look.direction(), look.perTick + LANDING_MARGIN, look.colour);
                }
                return true;
            }
            look.tick();
            if (!look.ended && look.still() && !Effects.drew(display)) {
                look.ended = true;
                beamEnd(level, look);
            }
            return now - look.seenAt > FORGET_BOLT_NANOS;
        });
        blades.values().removeIf(look -> now - look.seenAt > FORGET_BLADE_NANOS);
        hum(client, level, player);
    }

    /** Starts a hum on each holder of a lit blade in reach that has none yet, as many as {@link Tuning#MAX_HUMS}. */
    private void hum(Minecraft client, ClientLevel level, Entity player) {
        var sounds = client.getSoundManager();
        hums.values().removeIf(hum -> hum.isStopped() || !sounds.isActive(hum));
        for (var entity : level.entitiesForRendering()) {
            if (hums.size() >= Tuning.MAX_HUMS) {
                return;
            }
            if (!hums.containsKey(entity) && entity.distanceToSqr(player) < Tuning.HUM_RANGE * Tuning.HUM_RANGE && holdsBlade(entity)) {
                var hum = new SaberHum(entity, this::bladeSpeed);
                sounds.play(hum);
                hums.put(entity, hum);
            }
        }
    }

    private double bladeSpeed(Entity holder) {
        var look = blades.get(holder);
        return look == null || System.nanoTime() - look.seenAt > SPEED_NANOS ? 0 : look.speed;
    }

    static boolean holdsBlade(Entity entity) {
        var held = entity instanceof Display.ItemDisplay display ? display.getItemStack()
                : entity instanceof LivingEntity living ? living.getMainHandItem() : ItemStack.EMPTY;
        var glow = Glow.of(held);
        return glow != null && glow.blade();
    }

    /** A beam that met a block shows it at whichever of its ends lies against one. */
    private void beamEnd(ClientLevel level, BoltLook look) {
        var from = look.end(false);
        var to = look.end(true);
        var axis = to.subtract(from);
        if (axis.lengthSqr() < 1e-6) {
            return;
        }
        var along = axis.normalize();
        if (!impact(level, to.subtract(along.scale(BEAM_END_PROBE)), along, 2 * BEAM_END_PROBE, look.colour)) {
            impact(level, from.add(along.scale(BEAM_END_PROBE)), along.reverse(), 2 * BEAM_END_PROBE, look.colour);
        }
    }

    /**
     * A shot along {@code direction} from {@code from} that ends on a block within {@code reach} sparks there and leaves a
     * mark on its face. False when no block is that near.
     */
    boolean impact(ClientLevel level, Vec3 from, Vec3 direction, double reach, int colour) {
        var hit = level.clip(new ClipContext(from, from.add(direction.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        var face = hit.getDirection();
        var normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        var at = hit.getLocation();
        sparks(level, at.add(normal.scale(MARK_LIFT)), normal, Tuning.IMPACT_SPARKS, SPARK_SPEED);
        marks.add(at.add(normal.scale(MARK_LIFT)), normal, Tuning.MARK_RADIUS, colour);
        return true;
    }

    /** A bolt met a blade: sparks fly every way and the blade's colour flashes there. */
    void deflected(ToClient.Deflected deflected) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        var at = new Vec3(deflected.x(), deflected.y(), deflected.z());
        sparks(level, at, Vec3.ZERO, deflected.parried() ? Tuning.PARRY_SPARKS : Tuning.BLOCK_SPARKS, DEFLECT_SPARK_SPEED);
        flashes.add(at, Vec3.ZERO, deflected.parried() ? Tuning.PARRY_FLASH_RADIUS : Tuning.BLOCK_FLASH_RADIUS, deflected.colour());
    }

    private static void sparks(ClientLevel level, Vec3 at, Vec3 away, int count, double speed) {
        var random = ThreadLocalRandom.current();
        for (int spark = 0; spark < count; spark++) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z,
                    away.x * speed + random.nextDouble(-speed, speed),
                    away.y * speed + random.nextDouble(-speed, speed),
                    away.z * speed + random.nextDouble(-speed, speed));
        }
    }

    void clear() {
        bolts.clear();
        blades.clear();
        var sounds = Minecraft.getInstance().getSoundManager();
        hums.values().forEach(sounds::stop);
        hums.clear();
        marks.clear();
        flashes.clear();
    }
}
