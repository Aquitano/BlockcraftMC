package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * One bolt display as the mod draws it in place of its model: a white core and a glow in its colour along the model's
 * length, and a trail behind it as long as the bolt flies in {@link Tuning#BOLT_TRAIL_TICKS}, but never longer than it
 * has flown. A display that does not move is a beam and draws no trail. Where the display goes and how fast is read each
 * tick; where its model shows is read each frame.
 */
final class BoltLook implements SubmitNodeCollector.CustomGeometryRenderer {

    private static final float SIXTEENTH = 1 / 16f;
    private static final Vector3f A = new Vector3f();
    private static final Vector3f B = new Vector3f();
    private static final Vector3f REAR = new Vector3f();
    private static final Vector3f END = new Vector3f();
    private static final Vector3f SCALE = new Vector3f();

    final Entity display;
    int colour;
    long seenAt;
    private boolean placed;
    private Vec3 first = Vec3.ZERO;
    private Vec3 last = Vec3.ZERO;
    private int ticks;
    float perTick;
    private float travelled;
    float dirX;
    float dirY;
    float dirZ;
    /** The model's two ends in the world as last drawn. */
    private final double[] ends = new double[6];
    boolean ended;

    BoltLook(Entity display) {
        this.display = display;
    }

    /** Where the display went this tick, and so how fast and which way it flies. */
    void tick() {
        var at = display.position();
        if (!placed) {
            placed = true;
            first = at;
        } else {
            var moved = at.subtract(last);
            perTick = (float) moved.length();
            if (perTick > 1e-4f) {
                dirX = (float) (moved.x / perTick);
                dirY = (float) (moved.y / perTick);
                dirZ = (float) (moved.z / perTick);
            }
            travelled = (float) at.distanceTo(first);
        }
        last = at;
        ticks++;
    }

    boolean moving() {
        return perTick > 1e-3f;
    }

    /** Whether it has stood still for a tick since it showed, as a beam does. */
    boolean still() {
        return ticks >= 2 && !moving();
    }

    Vec3 direction() {
        return new Vec3(dirX, dirY, dirZ);
    }

    /** Notes where the model's ends show this frame, {@code camera} being where the pose's origin is in the world. */
    void seen(PoseStack.Pose pose, Vec3 camera, long now) {
        seenAt = now;
        pose.pose().transformPosition(Glow.BOLT.fromX, Glow.BOLT.fromY, Glow.BOLT.fromZ, A);
        pose.pose().transformPosition(Glow.BOLT.toX, Glow.BOLT.toY, Glow.BOLT.toZ, B);
        ends[0] = camera.x + A.x;
        ends[1] = camera.y + A.y;
        ends[2] = camera.z + A.z;
        ends[3] = camera.x + B.x;
        ends[4] = camera.y + B.y;
        ends[5] = camera.z + B.z;
    }

    Vec3 end(boolean to) {
        int at = to ? 3 : 0;
        return new Vec3(ends[at], ends[at + 1], ends[at + 2]);
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        var matrix = pose.pose();
        matrix.transformPosition(Glow.BOLT.fromX, Glow.BOLT.fromY, Glow.BOLT.fromZ, A);
        matrix.transformPosition(Glow.BOLT.toX, Glow.BOLT.toY, Glow.BOLT.toZ, B);
        float scale = matrix.transformDirection(1, 0, 0, SCALE).length() * SIXTEENTH;
        float glow = Tuning.BOLT_GLOW_SIXTEENTHS * scale;
        float core = Tuning.BOLT_CORE_SIXTEENTHS * scale;
        Light.beam(out, A, B, glow, colour, Tuning.BOLT_GLOW_ALPHA, Tuning.BOLT_GLOW_ALPHA);
        Light.beam(out, A, B, core, 0xFFFFFF, Tuning.BOLT_CORE_ALPHA, Tuning.BOLT_CORE_ALPHA);
        float trail = Math.min(Math.min(perTick * Tuning.BOLT_TRAIL_TICKS, Tuning.BOLT_TRAIL_MAX_BLOCKS), travelled);
        if (!moving() || trail <= core) {
            return;
        }
        boolean fromIsRear = A.x * dirX + A.y * dirY + A.z * dirZ < B.x * dirX + B.y * dirY + B.z * dirZ;
        REAR.set(fromIsRear ? A : B);
        REAR.sub(dirX * trail, dirY * trail, dirZ * trail, END);
        Light.beam(out, REAR, END, glow, colour, Tuning.BOLT_TRAIL_ALPHA, 0);
        Light.beam(out, REAR, END, core, 0xFFFFFF, Tuning.BOLT_TRAIL_ALPHA, 0);
    }
}
