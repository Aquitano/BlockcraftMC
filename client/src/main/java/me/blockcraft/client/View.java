package me.blockcraft.client;

import me.blockcraft.client.protocol.ToClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * The view down a blaster: the sights narrow it smoothly to the weapon's zoom whatever the FOV effects are set to, the
 * mouse turns it slower by as much, a long rifle's scope shows its reticle, and each bolt kicks it up and lets it come
 * back down. The kick plays out per frame through the mouse's turns, so it is as smooth as the picture.
 */
public final class View {

    private static final Identifier RETICLE = Identifier.parse("blockcraft:textures/misc/long_rifle_scope.png");
    /** How much of the way to its target the zoom goes each tick. */
    private static final float ZOOM_EASE = 0.4f;
    /** The reticle shows once the zoom has come this share of the way. */
    private static final float RETICLE_AT = 0.5f;
    /** Mouse turns are this many degrees per unit, so a turn of degrees is that divided by it. */
    private static final double DEGREES_PER_TURN = 0.15;
    private static final float KICK_TICKS = 1;
    private static final double NANOS_PER_TICK = 50_000_000;

    /** A mouse turn, in the game's turn units. */
    public record Turn(double yaw, double pitch) { }

    private float zoom = 1;
    private float lastZoom = 1;
    private float target = 1;
    private boolean scope;
    private double kickLeft;
    private double raised;
    private int recoveryTicks = 1;
    private long lastFrame;

    void tick(Minecraft client, float targetZoom, boolean scoped) {
        lastZoom = zoom;
        target = client.options.getCameraType().isFirstPerson() ? targetZoom : 1;
        zoom += (target - zoom) * ZOOM_EASE;
        if (Math.abs(zoom - target) < 0.005f) {
            zoom = target;
        }
        scope = scoped && target < 1;
    }

    /** Whether the sights hold the view, so the game's own narrowing for a slow walk stays out of it. */
    public boolean zoomed() {
        return target < 1 || zoom < 1;
    }

    public float fov(float fov, float partialTick) {
        return fov * Mth.lerp(Math.clamp(partialTick, 0, 1), lastZoom, zoom);
    }

    void kick(ToClient.Recoil recoil) {
        kickLeft += recoil.degrees();
        recoveryTicks = Math.max(1, recoil.recoveryTicks());
    }

    /** A mouse turn of {@code yaw} and {@code pitch}, slowed by the zoom and carrying this frame's share of the recoil. */
    public Turn turn(double yaw, double pitch, float partialTick) {
        long now = System.nanoTime();
        double ticks = lastFrame == 0 ? 0 : Math.min(2, (now - lastFrame) / NANOS_PER_TICK);
        lastFrame = now;
        double up = kickLeft * Math.min(1, ticks / KICK_TICKS);
        kickLeft -= up;
        raised += up;
        double down = kickLeft > 1e-3 ? 0 : raised * Math.min(1, ticks * 3 / recoveryTicks);
        raised -= down;
        double slowed = Mth.lerp(Math.clamp(partialTick, 0, 1), lastZoom, zoom);
        return new Turn(yaw * slowed, pitch * slowed + (down - up) / DEGREES_PER_TURN);
    }

    void drawReticle(GuiGraphicsExtractor graphics) {
        if (!scope || (1 - zoom) < (1 - target) * RETICLE_AT) {
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        graphics.blit(RenderPipelines.GUI_TEXTURED, RETICLE, 0, 0, 0, 0, width, height, width, height);
    }
}
