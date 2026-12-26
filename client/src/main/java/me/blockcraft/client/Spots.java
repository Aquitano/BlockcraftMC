package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Arrays;

/**
 * Short-lived round lights at fixed places in the world, as a bolt leaves on a wall or a blade flashes when it meets one:
 * a glow in the spot's colour with a white middle, both fading out over the spot's life. A spot with a normal lies on
 * that face; one without faces the camera. The newest replaces the oldest once all are taken.
 */
final class Spots implements SubmitNodeCollector.CustomGeometryRenderer {

    private static final float WHITE_SHARE = 0.35f;
    private static final Vector3f CENTRE = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();

    private final long lifeNanos;
    private final int alpha;
    private final double[] place;
    private final float[] normal;
    private final float[] radius;
    private final int[] colour;
    private final long[] born;
    private int next;
    private Vec3 camera = Vec3.ZERO;
    private long now;

    Spots(int capacity, float lifeSeconds, int alpha) {
        lifeNanos = (long) (lifeSeconds * 1e9);
        this.alpha = alpha;
        place = new double[capacity * 3];
        normal = new float[capacity * 3];
        radius = new float[capacity];
        colour = new int[capacity];
        born = new long[capacity];
        clear();
    }

    void add(Vec3 at, Vec3 facing, float size, int rgb) {
        int i = next * 3;
        place[i] = at.x;
        place[i + 1] = at.y;
        place[i + 2] = at.z;
        normal[i] = (float) facing.x;
        normal[i + 1] = (float) facing.y;
        normal[i + 2] = (float) facing.z;
        radius[next] = size;
        colour[next] = rgb;
        born[next] = System.nanoTime();
        next = (next + 1) % born.length;
    }

    /** Whether any spot still shows, noting where the camera is for drawing them this frame. */
    boolean showing(Vec3 camera, long now) {
        this.camera = camera;
        this.now = now;
        for (long each : born) {
            if (now - each < lifeNanos) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        var matrix = pose.pose();
        for (int spot = 0; spot < born.length; spot++) {
            float left = 1 - (float) (now - born[spot]) / lifeNanos;
            if (left <= 0 || left > 1) {
                continue;
            }
            int i = spot * 3;
            matrix.transformPosition((float) (place[i] - camera.x), (float) (place[i + 1] - camera.y), (float) (place[i + 2] - camera.z),
                    CENTRE);
            matrix.transformDirection(normal[i], normal[i + 1], normal[i + 2], NORMAL);
            Light.disc(out, CENTRE, NORMAL, radius[spot], colour[spot], (int) (alpha * left));
            Light.disc(out, CENTRE, NORMAL, radius[spot] * WHITE_SHARE, 0xFFFFFF, (int) (alpha * left * left));
        }
    }

    void clear() {
        Arrays.fill(born, Long.MIN_VALUE / 2);
    }
}
