package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import me.blockcraft.client.protocol.ToClient;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clone Wars' light as the mod draws it. Items whose pack model it knows ({@link Glow}) are tagged as their render state
 * is filled and drawn through it: a bolt or beam in place of its model, a lit blade over the pack's. Bolts that land on a
 * block leave sparks and a glowing mark, a bolt meeting a blade flashes in the blade's colour, and a held blade hums.
 * Force lightning ({@link Lightning}) and the beams that mark an orbital strike ({@link Beacons}) are drawn as the server
 * describes them.
 */
public final class Glows {

    /** An item render state, which makes its tag the first time it is asked, as it first shows one of {@link Glow}'s models. */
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
    private static final double MARK_LIFT = 0.02;
    private static final double SPARK_SPEED = 0.12;
    private static final double DEFLECT_SPARK_SPEED = 0.25;

    private final Map<Entity, BoltLook> bolts = new IdentityHashMap<>();
    private final Map<Entity, BladeLook> blades = new IdentityHashMap<>();
    private final Map<Entity, SaberHum> hums = new IdentityHashMap<>();
    private final Spots marks = new Spots(Tuning.MAX_MARKS, Tuning.MARK_SECONDS, Tuning.MARK_ALPHA);
    private final Spots flashes = new Spots(Tuning.MAX_FLASHES, Tuning.FLASH_SECONDS, Tuning.FLASH_ALPHA);
    private final Lightning lightning = new Lightning();
    private final Beacons beacons = new Beacons();

    /** As {@code stack}'s render state is filled for {@code owner} in {@code context}, after the state was cleared. */
    public void tag(Tagged state, ItemStack stack, ItemDisplayContext context, @Nullable ItemOwner owner) {
        var glow = Glow.of(stack, context);
        if (glow == null || !(owner instanceof Entity entity)) {
            return;
        }
        var tag = state.blockcraft$tag();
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
            look.seenAt = now;
            collector.submitCustomGeometry(poseStack, Light.TYPE, look);
            return true;
        }
        var look = blades.computeIfAbsent(owner, holder -> new BladeLook());
        look.seen(glow, tag.colour, poseStack.last(), tag.inView, camera, now);
        collector.submitCustomGeometry(poseStack, Light.TYPE, look);
        return false;
    }

    /** The marks, flashes, lightning and beacons, once a frame with the level's other submissions. */
    void collectSubmits(LevelRenderContext context) {
        if (ShadowPass.now()) {
            return;
        }
        var client = Minecraft.getInstance();
        var camera = client.gameRenderer.mainCamera().position();
        long now = System.nanoTime();
        submit(context, marks, camera, now);
        submit(context, flashes, camera, now);
        if (lightning.showing(client)) {
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), Light.TYPE, lightning);
        }
        if (beacons.showing(camera, now)) {
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), Light.TYPE, beacons);
        }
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
            if (look.display.isRemoved() || look.display.level() != level) {
                return true;
            }
            look.tick();
            return now - look.seenAt > FORGET_BOLT_NANOS;
        });
        blades.values().removeIf(look -> now - look.seenAt > FORGET_BLADE_NANOS);
        hum(client, level, player);
        lightning.tick(client);
        beacons.tick();
    }

    /**
     * Stops each hum whose holder is out of reach, gone or without a lit blade, then starts one on each holder of a lit
     * blade in reach that has none yet, as many as {@link Tuning#MAX_HUMS}.
     */
    private void hum(Minecraft client, ClientLevel level, Entity player) {
        var sounds = client.getSoundManager();
        hums.values().removeIf(hum -> {
            if (!hum.isStopped() && sounds.isActive(hum) && humming(hum.holder(), level, player)) {
                return false;
            }
            sounds.stop(hum);
            return true;
        });
        for (var entity : level.entitiesForRendering()) {
            if (hums.size() >= Tuning.MAX_HUMS) {
                return;
            }
            if (!hums.containsKey(entity) && humming(entity, level, player)) {
                var hum = new SaberHum(entity, this::bladeSpeed);
                sounds.play(hum);
                hums.put(entity, hum);
            }
        }
    }

    private static boolean humming(Entity holder, ClientLevel level, Entity player) {
        return !holder.isRemoved() && holder.level() == level && holder.distanceToSqr(player) < Tuning.HUM_RANGE * Tuning.HUM_RANGE
                && holdsBlade(holder);
    }

    /** How fast the holder's blade moves for its hum: its tip's speed, or a swing's for a blade in the player's own view. */
    private double bladeSpeed(Entity holder) {
        var look = blades.get(holder);
        if (look == null || System.nanoTime() - look.seenAt > SPEED_NANOS) {
            return 0;
        }
        if (look.inView && holder instanceof LivingEntity living) {
            return Tuning.HUM_FULL_SPEED * Math.sin(Math.PI * living.getSwingAnimation(1));
        }
        return look.speed;
    }

    static boolean holdsBlade(Entity entity) {
        var held = entity instanceof Display.ItemDisplay display ? display.getItemStack()
                : entity instanceof LivingEntity living ? living.getMainHandItem() : ItemStack.EMPTY;
        var glow = Glow.of(held);
        return glow != null && glow.blade();
    }

    /** A shot ended on a block, as the server saw it: sparks fly off the face and its colour marks it. */
    void impact(ToClient.Impact impact) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        var face = Direction.valueOf(impact.face().name());
        var normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        var at = new Vec3(impact.x(), impact.y(), impact.z()).add(normal.scale(MARK_LIFT));
        sparks(level, at, normal, Tuning.IMPACT_SPARKS, SPARK_SPEED);
        marks.add(at, normal, Tuning.MARK_RADIUS, impact.colour());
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

    void lightning(ToClient.ForceLightning message) {
        lightning.receive(message);
    }

    void beacon(ToClient.Beacon beacon) {
        beacons.receive(beacon);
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
        lightning.clear();
        beacons.clear();
    }
}
