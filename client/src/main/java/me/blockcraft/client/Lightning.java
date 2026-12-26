package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.blockcraft.client.protocol.ToClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Force lightning as the mod draws it: from the caster's hand to each fighter it strikes, or into the air, a jagged arc
 * of violet light round a white core, with forks off it. Every {@link Tuning#LIGHTNING_RESHAPE_TICKS} each arc jumps to a
 * new shape and brightness. Its ends follow the entities the server named, where this client draws them; the caster's
 * own hand in first person sits at a fixed place in the view, and their own arc into the air follows their own look.
 * Arcs thin as they near the eye, so none fills the view. Only the render thread touches this, so the scratch vectors
 * are shared.
 */
final class Lightning implements SubmitNodeCollector.CustomGeometryRenderer {

    private static final Vector3fc FACING_CAMERA = new Vector3f();
    private static final Vector3d FROM = new Vector3d();
    private static final Vector3d TO = new Vector3d();
    private static final Vector3d TO_POINT = new Vector3d();
    private static final Vector3f[] ARC = points(ArcShape.POINTS);
    private static final Vector3f[] FORK = points(ArcShape.FORK_POINTS);

    private static final class Cast {
        private ToClient.ForceLightning message;
        private long until;
        private long shapedAt = Long.MIN_VALUE / 2;
        private final ArcShape[] shapes = new ArcShape[Tuning.MAX_LIGHTNING_ARCS];
        private final Vector3d air = new Vector3d();
        private boolean ownAir;

        private Cast(ToClient.ForceLightning message) {
            this.message = message;
            for (int arc = 0; arc < shapes.length; arc++) {
                shapes[arc] = new ArcShape();
            }
        }

        private int arcs() {
            return Math.min(message.to().size(), shapes.length);
        }
    }

    private final List<Cast> casts = new ArrayList<>();
    private final Random random = new Random();
    private long tick;
    private ClientLevel level;
    private Camera camera;
    private Entity self;
    private boolean firstPerson;
    private float partialTick;

    void receive(ToClient.ForceLightning message) {
        for (var cast : casts) {
            if (cast.message.caster() == message.caster()) {
                cast.message = message;
                cast.until = tick + message.ticks();
                return;
            }
        }
        if (casts.size() < Tuning.MAX_LIGHTNING_CASTS) {
            var cast = new Cast(message);
            cast.until = tick + message.ticks();
            casts.add(cast);
        }
    }

    /** Ends what ran out, reshapes what is due, aims the player's own arc into the air and throws sparks off every end. */
    void tick(Minecraft client) {
        tick++;
        casts.removeIf(cast -> tick > cast.until);
        if (casts.isEmpty() || !frame(client, 1)) {
            return;
        }
        var sparks = ThreadLocalRandom.current();
        for (var cast : casts) {
            aimOwn(cast);
            if (!origin(cast)) {
                continue;
            }
            boolean reshape = tick - cast.shapedAt >= Tuning.LIGHTNING_RESHAPE_TICKS;
            if (reshape) {
                cast.shapedAt = tick;
            }
            if (!(firstPerson && mine(cast))) {
                spark(sparks, FROM);
            }
            for (int arc = 0; arc < cast.arcs(); arc++) {
                if (!end(cast, cast.message.to().get(arc), TO)) {
                    continue;
                }
                spark(sparks, TO);
                if (reshape) {
                    float length = (float) Math.max(FROM.distance(TO), 1);
                    random.setSeed(cast.message.seed() * 31 + tick / Tuning.LIGHTNING_RESHAPE_TICKS * 7 + arc);
                    cast.shapes[arc].reshape(random, Tuning.LIGHTNING_ROUGHNESS,
                            Math.min(Tuning.LIGHTNING_FORK_MIN_BLOCKS / length, 0.4f),
                            Math.min(Tuning.LIGHTNING_FORK_MAX_BLOCKS / length, 0.5f), Tuning.LIGHTNING_DIMMEST);
                }
            }
        }
    }

    /** The player's own arc that struck nobody runs along their own look, to the first block in its way. */
    private void aimOwn(Cast cast) {
        cast.ownAir = mine(cast) && self.isAlive();
        if (!cast.ownAir) {
            return;
        }
        var eye = self.getEyePosition();
        var reach = eye.add(self.getViewVector(1).scale(cast.message.reach()));
        var hit = level.clip(new ClipContext(eye, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self));
        var at = hit.getLocation();
        cast.air.set(at.x, at.y, at.z);
    }

    private void spark(Random sparks, Vector3d at) {
        level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, sparks.nextDouble(-0.08, 0.08),
                sparks.nextDouble(-0.08, 0.08), sparks.nextDouble(-0.08, 0.08));
    }

    /** Whether any arc shows, noting this frame's camera for drawing them. */
    boolean showing(Minecraft client) {
        return !casts.isEmpty() && frame(client, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    private boolean frame(Minecraft client, float partialTick) {
        level = client.level;
        self = client.player;
        camera = client.gameRenderer.mainCamera();
        firstPerson = !camera.isDetached() && camera.entity() == self;
        this.partialTick = partialTick;
        return level != null && self != null;
    }

    private boolean mine(Cast cast) {
        return cast.message.caster() == self.getId();
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        var matrix = pose.pose();
        var eye = camera.position();
        for (var cast : casts) {
            if (!origin(cast)) {
                continue;
            }
            place(matrix, eye, FROM, ARC[0]);
            float handRadius = Tuning.LIGHTNING_HAND_RADIUS * thinning(ARC[0]);
            Light.disc(out, ARC[0], FACING_CAMERA, handRadius, Tuning.LIGHTNING_COLOUR, Tuning.LIGHTNING_END_ALPHA);
            for (int arc = 0; arc < cast.arcs(); arc++) {
                if (end(cast, cast.message.to().get(arc), TO)) {
                    draw(out, matrix, eye, cast.shapes[arc]);
                }
            }
        }
    }

    /** One arc from {@link #FROM} to {@link #TO}, its forks and a flash where it ends. */
    private static void draw(VertexConsumer out, Matrix4f matrix, Vec3 eye, ArcShape shape) {
        double dx = TO.x - FROM.x;
        double dy = TO.y - FROM.y;
        double dz = TO.z - FROM.z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 0.05) {
            return;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        double sx = -dz;
        double sz = dx;
        double sy = 0;
        double side = Math.sqrt(sx * sx + sz * sz);
        if (side < 1e-4) {
            sx = 1;
            sz = 0;
            side = 1;
        }
        sx /= side;
        sz /= side;
        double ux = sy * dz - sz * dy;
        double uy = sz * dx - sx * dz;
        double uz = sx * dy - sy * dx;
        int alpha = (int) (Tuning.LIGHTNING_GLOW_ALPHA * shape.brightness);
        int core = (int) (Tuning.LIGHTNING_CORE_ALPHA * shape.brightness);
        line(out, matrix, eye, shape.arc, ARC, length, dx, dy, dz, sx, sy, sz, ux, uy, uz, 1, alpha, core);
        for (int fork = 0; fork < shape.forkCount; fork++) {
            line(out, matrix, eye, shape.forks[fork], FORK, length, dx, dy, dz, sx, sy, sz, ux, uy, uz,
                    Tuning.LIGHTNING_FORK_WIDTH, alpha, core);
        }
        var tip = ARC[ARC.length - 1];
        float flash = Tuning.LIGHTNING_END_RADIUS * thinning(tip);
        Light.disc(out, tip, FACING_CAMERA, flash, Tuning.LIGHTNING_COLOUR, (int) (Tuning.LIGHTNING_END_ALPHA * shape.brightness));
        Light.disc(out, tip, FACING_CAMERA, flash * 0.4f, 0xFFFFFF, (int) (Tuning.LIGHTNING_END_ALPHA * shape.brightness));
    }

    /**
     * The points of {@code shape}, an arc or a fork in the arc's frame, placed along the arc and drawn as a glow round a
     * core, {@code width} as wide as the arc. A fork fades towards its tip.
     */
    private static void line(VertexConsumer out, Matrix4f matrix, Vec3 eye, float[] shape, Vector3f[] into,
                             double length, double dx, double dy, double dz, double sx, double sy, double sz, double ux, double uy,
                             double uz, float width, int alpha, int core) {
        int count = into.length;
        for (int point = 0; point < count; point++) {
            int i = point * 3;
            double along = shape[i] * length;
            double across = shape[i + 1] * length;
            double up = shape[i + 2] * length;
            TO_POINT.set(FROM.x + dx * along + sx * across + ux * up, FROM.y + dy * along + sy * across + uy * up,
                    FROM.z + dz * along + sz * across + uz * up);
            place(matrix, eye, TO_POINT, into[point]);
        }
        boolean fork = width < 1;
        for (int segment = 0; segment + 1 < count; segment++) {
            var a = into[segment];
            var b = into[segment + 1];
            float thin = thinning(a, b) * width;
            float fadeA = fork ? 1 - (float) segment / (count - 1) : 1;
            float fadeB = fork ? 1 - (float) (segment + 1) / (count - 1) : 1;
            Light.beam(out, a, b, Tuning.LIGHTNING_GLOW_RADIUS * thin, Tuning.LIGHTNING_COLOUR, (int) (alpha * fadeA),
                    (int) (alpha * fadeB));
            Light.beam(out, a, b, Tuning.LIGHTNING_CORE_RADIUS * thin, Tuning.LIGHTNING_CORE_COLOUR, (int) (core * fadeA),
                    (int) (core * fadeB));
        }
    }

    private static void place(Matrix4f matrix, Vec3 eye, Vector3d at, Vector3f into) {
        matrix.transformPosition((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), into);
    }

    /** How much of its width a line keeps this far from the eye, which sits at the origin of the drawing space. */
    private static float thinning(Vector3fc at) {
        return Math.clamp(at.length() / Tuning.LIGHTNING_FULL_WIDTH_BLOCKS, Tuning.LIGHTNING_NEAREST_WIDTH, 1);
    }

    private static float thinning(Vector3fc a, Vector3fc b) {
        return Math.min(thinning(a), thinning(b));
    }

    /** Where the cast's arcs start into {@link #FROM}: the hand the server placed, or the player's own in first person. */
    private boolean origin(Cast cast) {
        if (firstPerson && mine(cast)) {
            var eye = camera.position();
            var forward = camera.forwardVector();
            var left = camera.leftVector();
            var up = camera.upVector();
            FROM.set(eye.x + forward.x() * Tuning.CAST_HAND_FORWARD + left.x() * Tuning.CAST_HAND_LEFT - up.x() * Tuning.CAST_HAND_DROP,
                    eye.y + forward.y() * Tuning.CAST_HAND_FORWARD + left.y() * Tuning.CAST_HAND_LEFT - up.y() * Tuning.CAST_HAND_DROP,
                    eye.z + forward.z() * Tuning.CAST_HAND_FORWARD + left.z() * Tuning.CAST_HAND_LEFT - up.z() * Tuning.CAST_HAND_DROP);
            return true;
        }
        return anchor(cast.message.from(), FROM);
    }

    private boolean end(Cast cast, ToClient.Anchor anchor, Vector3d into) {
        if (cast.ownAir && anchor instanceof ToClient.Anchor.At) {
            into.set(cast.air);
            return true;
        }
        return anchor(anchor, into);
    }

    /** Where {@code anchor} is this frame, false for an entity this client does not have. */
    private boolean anchor(ToClient.Anchor anchor, Vector3d into) {
        switch (anchor) {
            case ToClient.Anchor.At(double x, double y, double z) -> into.set(x, y, z);
            case ToClient.Anchor.OnEntity(int id, float x, float y, float z) -> {
                var entity = level.getEntity(id);
                if (entity == null) {
                    return false;
                }
                into.set(Mth.lerp(partialTick, entity.xo, entity.getX()) + x, Mth.lerp(partialTick, entity.yo, entity.getY()) + y,
                        Mth.lerp(partialTick, entity.zo, entity.getZ()) + z);
            }
        }
        return true;
    }

    private static Vector3f[] points(int count) {
        var points = new Vector3f[count];
        for (int point = 0; point < count; point++) {
            points[point] = new Vector3f();
        }
        return points;
    }

    void clear() {
        casts.clear();
        level = null;
        camera = null;
        self = null;
    }
}
