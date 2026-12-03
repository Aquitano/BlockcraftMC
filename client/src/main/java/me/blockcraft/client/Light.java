package me.blockcraft.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Soft light added onto the picture, drawn as quads in a space with the camera at its origin. It goes through vanilla's
 * eyes render type over a plain white texture: unlit and tested against depth without writing it, so its faded edges
 * hide nothing drawn after it. Iris draws it as spider eyes, which add their light by default; vanilla blends it as
 * glass. Light is strongest along a line or at a centre and fades to nothing at the edges, so the texture adds nothing
 * to the softness. Only the render thread draws, so the scratch vectors are shared.
 */
final class Light {

    static final RenderType TYPE = RenderTypes.eyes(Identifier.parse("blockcraft:textures/client/white.png"));

    private static final int DISC_EDGES = 8;
    private static final float[] COS = new float[DISC_EDGES + 1];
    private static final float[] SIN = new float[DISC_EDGES + 1];
    private static final Vector3fc FACING_CAMERA = new Vector3f();
    private static final Vector3f DIR = new Vector3f();
    private static final Vector3f MID = new Vector3f();
    private static final Vector3f SIDE = new Vector3f();
    private static final Vector3f CAP = new Vector3f();
    private static final Vector3f[] ROW = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Vector3f P1 = new Vector3f();
    private static final Vector3f P2 = new Vector3f();
    private static final Vector3f EDGE = new Vector3f();
    private static final Vector3f NEXT = new Vector3f();
    private static final Vector3f U = new Vector3f();
    private static final Vector3f V = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f AB = new Vector3f();
    private static final Vector3f AD = new Vector3f();

    static {
        for (int edge = 0; edge <= DISC_EDGES; edge++) {
            double angle = 2 * Math.PI * edge / DISC_EDGES;
            COS[edge] = (float) Math.cos(angle);
            SIN[edge] = (float) Math.sin(angle);
        }
    }

    private Light() {
    }

    /**
     * A ribbon from {@code a} to {@code b} turned to face the camera, {@code radius} wide to each side and rounded off as
     * far past each end. Its light is {@code alphaA} at {@code a}, {@code alphaB} at {@code b} and nothing at its edges.
     * Seen nearly along its line, where the ribbon thins to nothing, each end also shows as a round light facing the camera,
     * fully once seen end-on.
     */
    static void beam(VertexConsumer out, Vector3fc a, Vector3fc b, float radius, int rgb, int alphaA, int alphaB) {
        b.sub(a, DIR);
        float length = DIR.length();
        if (length < 1e-5f || radius <= 0) {
            return;
        }
        DIR.div(length);
        a.add(b, MID).mul(0.5f);
        float facing = Math.abs(MID.dot(DIR)) / Math.max(MID.length(), 1e-5f);
        MID.negate(SIDE).cross(DIR);
        if (SIDE.lengthSquared() < 1e-10f) {
            DIR.cross(Math.abs(DIR.y) < 0.9f ? SIDE.set(0, 1, 0) : SIDE.set(1, 0, 0), SIDE);
        }
        SIDE.normalize(radius);
        DIR.mul(radius, CAP);
        a.sub(CAP, ROW[0]);
        ROW[1].set(a);
        ROW[2].set(b);
        b.add(CAP, ROW[3]);
        for (int row = 0; row < 3; row++) {
            var here = ROW[row];
            var next = ROW[row + 1];
            for (int side = -1; side <= 1; side += 2) {
                here.fma(side, SIDE, P1);
                next.fma(side, SIDE, P2);
                quad(out, here, P1, P2, next, argb(rgb, along(row, alphaA, alphaB)), argb(rgb, 0), argb(rgb, 0),
                        argb(rgb, along(row + 1, alphaA, alphaB)));
            }
        }
        float endOn = Math.clamp((facing - Tuning.END_ON_COSINE) / (1 - Tuning.END_ON_COSINE), 0, 1);
        if (endOn > 0) {
            disc(out, a, FACING_CAMERA, radius, rgb, (int) (alphaA * endOn));
            disc(out, b, FACING_CAMERA, radius, rgb, (int) (alphaB * endOn));
        }
    }

    /** A round light of {@code radius} at {@code centre} across the plane of {@code normal}, or facing the camera without one. */
    static void disc(VertexConsumer out, Vector3fc centre, Vector3fc normal, float radius, int rgb, int alpha) {
        if (alpha <= 0) {
            return;
        }
        if (normal.lengthSquared() < 1e-10f) {
            centre.negate(NORMAL);
        } else {
            NORMAL.set(normal);
        }
        if (NORMAL.lengthSquared() < 1e-10f) {
            NORMAL.set(0, 0, 1);
        }
        NORMAL.normalize();
        NORMAL.cross(Math.abs(NORMAL.y) < 0.9f ? U.set(0, 1, 0) : U.set(1, 0, 0), U).normalize(radius);
        NORMAL.cross(U, V).normalize(radius);
        int middle = argb(rgb, alpha);
        int edge = argb(rgb, 0);
        for (int step = 0; step < DISC_EDGES; step++) {
            centre.fma(COS[step], U, EDGE).fma(SIN[step], V);
            centre.fma(COS[step + 1], U, NEXT).fma(SIN[step + 1], V);
            quad(out, centre, EDGE, NEXT, centre, middle, edge, edge, middle);
        }
    }

    /** One quad, wound to face the camera so that back-face culling keeps it. */
    static void quad(VertexConsumer out, Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d, int colourA, int colourB, int colourC,
                     int colourD) {
        b.sub(a, AB);
        d.sub(a, AD);
        if (AB.cross(AD).dot(a) <= 0) {
            vertex(out, a, colourA);
            vertex(out, b, colourB);
            vertex(out, c, colourC);
            vertex(out, d, colourD);
        } else {
            vertex(out, a, colourA);
            vertex(out, d, colourD);
            vertex(out, c, colourC);
            vertex(out, b, colourB);
        }
    }

    /** The light on row {@code row} of a beam: none on the rounded ends, as given at either end of the line. */
    private static int along(int row, int alphaA, int alphaB) {
        return switch (row) {
            case 1 -> alphaA;
            case 2 -> alphaB;
            default -> 0;
        };
    }

    static int argb(int rgb, int alpha) {
        return Math.clamp(alpha, 0, 255) << 24 | rgb & 0xFFFFFF;
    }

    private static void vertex(VertexConsumer out, Vector3fc at, int argb) {
        out.addVertex(at.x(), at.y(), at.z(), argb, 0.5f, 0.5f, OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0, 1, 0);
    }
}
