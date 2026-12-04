package me.blockcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.blockcraft.client.protocol.ToClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The beams that mark where an orbital strike will fall: a pillar of light in the strike's colour round a white core,
 * brightest at the ground and fading out at its top, over a glow on the ground, all pulsing. A message for a spot already
 * marked replaces that mark; the oldest makes way once all are taken.
 */
final class Beacons implements SubmitNodeCollector.CustomGeometryRenderer {

    private static final Vector3f BASE = new Vector3f();
    private static final Vector3f TOP = new Vector3f();
    private static final Vector3f UP = new Vector3f();

    private record Beam(ToClient.Beacon beacon, long until) { }

    private final List<Beam> beams = new ArrayList<>();
    private long tick;
    private Vec3 camera = Vec3.ZERO;
    private long now;

    void receive(ToClient.Beacon beacon) {
        beams.removeIf(beam -> beam.beacon().x() == beacon.x() && beam.beacon().y() == beacon.y() && beam.beacon().z() == beacon.z());
        if (beams.size() >= Tuning.MAX_BEACONS) {
            beams.removeFirst();
        }
        beams.add(new Beam(beacon, tick + beacon.ticks()));
    }

    void tick() {
        tick++;
        beams.removeIf(beam -> tick > beam.until());
    }

    /** Whether any beam stands, noting where the camera is for drawing them this frame. */
    boolean showing(Vec3 camera, long now) {
        this.camera = camera;
        this.now = now;
        return !beams.isEmpty();
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer out) {
        var matrix = pose.pose();
        float pulse = 1 - Tuning.BEACON_PULSE_DEPTH
                * (0.5f + 0.5f * (float) Math.sin(now * 2 * Math.PI / (Tuning.BEACON_PULSE_SECONDS * 1e9)));
        matrix.transformDirection(0, 1, 0, UP);
        for (var beam : beams) {
            var beacon = beam.beacon();
            float x = (float) (beacon.x() - camera.x);
            float y = (float) (beacon.y() - camera.y);
            float z = (float) (beacon.z() - camera.z);
            matrix.transformPosition(x, y, z, BASE);
            matrix.transformPosition(x, y + beacon.height(), z, TOP);
            int glow = (int) (Tuning.BEACON_GLOW_ALPHA * pulse);
            Light.beam(out, BASE, TOP, Tuning.BEACON_GLOW_RADIUS, beacon.colour(), glow, 0);
            Light.beam(out, BASE, TOP, Tuning.BEACON_CORE_RADIUS, 0xFFFFFF, (int) (Tuning.BEACON_CORE_ALPHA * pulse), 0);
            Light.disc(out, BASE, UP, Tuning.BEACON_GROUND_RADIUS, beacon.colour(), glow);
        }
    }

    void clear() {
        beams.clear();
    }
}
