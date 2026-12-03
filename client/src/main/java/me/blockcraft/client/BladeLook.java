package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One holder's lit blade as the mod draws it over the pack's: a white core and a glow in the blade's colour, and a
 * ribbon through where the blade was over the last {@link Tuning#BLADE_TRAIL_SECONDS}, which a still blade folds flat.
 * Where it was is kept in the world, or in the view for a blade in the player's own hand, which turns with the camera.
 */
final class BladeLook implements SubmitNodeCollector.CustomGeometryRenderer {

    private static final int SAMPLES = Tuning.BLADE_TRAIL_SAMPLES;
    private static final long TRAIL_NANOS = (long) (Tuning.BLADE_TRAIL_SECONDS * 1e9);
    private static final long SAMPLE_NANOS = TRAIL_NANOS / (SAMPLES - 1);
    private static final float SIXTEENTH = 1 / 16f;
    private static final float SPEED_EASE = 0.5f;
    private static final Vector3f A = new Vector3f();
    private static final Vector3f B = new Vector3f();
    private static final Vector3f SCALE = new Vector3f();
    private static final Vector3f[] TRAIL = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};

    private Glow glow = Glow.BLADE;
    int colour;
    long seenAt;
    /** How fast the tip moves, in blocks a second. */
    float speed;
    private boolean inView;
    private final double[] base = new double[SAMPLES * 3];
    private final double[] tip = new double[SAMPLES * 3];
    private final long[] at = new long[SAMPLES];
    private int head;
    private int count;
    private long headOpened;
    /** Where the trail's samples are measured from this frame: the camera in the world, or nothing in the view. */
    private Vec3 origin = Vec3.ZERO;
    /** Turns the pose's axes, the world's, into those the samples are kept in: the view's for a blade in view. */
    private final Quaternionf kept = new Quaternionf();

    /**
     * Notes where the blade shows this frame. {@code camera} is where the pose's origin is in the world, unless the blade
     * is {@code inView}, whose pose has the camera's turn undone and is turned back into the view here. Each sample stands
     * for a slice of the trail's time; the newest follows the blade until its slice is over.
     */
    void seen(Glow glow, int colour, PoseStack.Pose pose, boolean inView, Camera camera, long now) {
        this.glow = glow;
        this.colour = colour;
        seenAt = now;
        if (inView != this.inView) {
            this.inView = inView;
            count = 0;
        }
        origin = inView ? Vec3.ZERO : camera.position();
        if (inView) {
            camera.rotation().conjugate(kept);
        } else {
            kept.identity();
        }
        kept.transform(pose.pose().transformPosition(glow.fromX, glow.fromY, glow.fromZ, A));
        kept.transform(pose.pose().transformPosition(glow.toX, glow.toY, glow.toZ, B));
        if (count == 0 || now - headOpened >= SAMPLE_NANOS) {
            if (count > 0) {
                ease(now);
            }
            head = (head + 1) % SAMPLES;
            count = Math.min(count + 1, SAMPLES);
            headOpened = now;
        }
        write(head, now);
    }

    private void ease(long now) {
        int i = head * 3;
        double dx = origin.x + B.x - tip[i];
        double dy = origin.y + B.y - tip[i + 1];
        double dz = origin.z + B.z - tip[i + 2];
        double seconds = Math.max(1e-3, (now - at[head]) / 1e9);
        float moved = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) / seconds);
        speed += (moved - speed) * SPEED_EASE;
    }

    private void write(int slot, long now) {
        int i = slot * 3;
        base[i] = origin.x + A.x;
        base[i + 1] = origin.y + A.y;
        base[i + 2] = origin.z + A.z;
        tip[i] = origin.x + B.x;
        tip[i + 1] = origin.y + B.y;
        tip[i + 2] = origin.z + B.z;
        at[slot] = now;
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        var matrix = pose.pose();
        matrix.transformPosition(glow.fromX, glow.fromY, glow.fromZ, A);
        matrix.transformPosition(glow.toX, glow.toY, glow.toZ, B);
        float scale = matrix.transformDirection(1, 0, 0, SCALE).length() * SIXTEENTH;
        Light.beam(out, A, B, Tuning.BLADE_GLOW_SIXTEENTHS * scale, colour, Tuning.BLADE_GLOW_ALPHA, Tuning.BLADE_GLOW_ALPHA);
        if (glow.core) {
            Light.beam(out, A, B, Tuning.BLADE_CORE_SIXTEENTHS * scale, 0xFFFFFF, Tuning.BLADE_CORE_ALPHA, Tuning.BLADE_CORE_ALPHA);
        }
        trail(out);
    }

    private void trail(VertexConsumer out) {
        int newer = head;
        float newerFade = 1;
        for (int step = 1; step < count; step++) {
            int older = Math.floorMod(head - step, SAMPLES);
            float olderFade = 1 - (float) (seenAt - at[older]) / TRAIL_NANOS;
            if (olderFade <= 0) {
                return;
            }
            place(TRAIL[0], base, newer);
            place(TRAIL[1], tip, newer);
            place(TRAIL[2], tip, older);
            place(TRAIL[3], base, older);
            Light.quad(out, TRAIL[0], TRAIL[1], TRAIL[2], TRAIL[3],
                    Light.argb(colour, (int) (Tuning.BLADE_TRAIL_BASE_ALPHA * newerFade)),
                    Light.argb(colour, (int) (Tuning.BLADE_TRAIL_TIP_ALPHA * newerFade)),
                    Light.argb(colour, (int) (Tuning.BLADE_TRAIL_TIP_ALPHA * olderFade)),
                    Light.argb(colour, (int) (Tuning.BLADE_TRAIL_BASE_ALPHA * olderFade)));
            newer = older;
            newerFade = olderFade;
        }
    }

    private void place(Vector3f into, double[] samples, int slot) {
        int i = slot * 3;
        kept.transformInverse(into.set((float) (samples[i] - origin.x), (float) (samples[i + 1] - origin.y),
                (float) (samples[i + 2] - origin.z)));
    }
}
