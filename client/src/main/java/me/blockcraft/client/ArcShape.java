package me.blockcraft.client;

import java.util.Random;

/**
 * The jagged line of one Force lightning arc and the forks that split off it, in the arc's own frame: x runs from 0 at
 * its start to 1 at its end, y and z lie square to it, all as shares of the arc's length. Each level halves every
 * segment and pushes the new middle sideways by up to {@code roughness} of that segment's length, so the arc keeps its
 * ends and zigzags between them. Points are triples of floats, rewritten in place on each reshape.
 */
final class ArcShape {

    static final int LEVELS = 3;
    static final int POINTS = (1 << LEVELS) + 1;
    static final int FORK_LEVELS = 2;
    static final int FORK_POINTS = (1 << FORK_LEVELS) + 1;
    static final int MAX_FORKS = 2;
    /** How far a fork bends off the arc's line, as a share of a step square to it. */
    private static final float FORK_BEND = 0.8f;
    private static final float[] SIDE = new float[3];

    final float[] arc = new float[POINTS * 3];
    final float[][] forks = new float[MAX_FORKS][FORK_POINTS * 3];
    int forkCount;
    /** How bright this shape flashes, from {@code dimmest} to 1. */
    float brightness = 1;

    /** A new shape from {@code random}, with one fork or more, each {@code minFork} to {@code maxFork} of the arc's length. */
    void reshape(Random random, float roughness, float minFork, float maxFork, float dimmest) {
        arc[0] = arc[1] = arc[2] = 0;
        int last = (POINTS - 1) * 3;
        arc[last] = 1;
        arc[last + 1] = arc[last + 2] = 0;
        displace(arc, LEVELS, roughness, random);
        forkCount = 1 + random.nextInt(MAX_FORKS);
        for (int index = 0; index < forkCount; index++) {
            int at = (1 + random.nextInt(POINTS - 2)) * 3;
            float dx = arc[at + 3] - arc[at];
            float dy = arc[at + 4] - arc[at + 1];
            float dz = arc[at + 5] - arc[at + 2];
            float along = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            var fork = forks[index];
            fork[0] = arc[at];
            fork[1] = arc[at + 1];
            fork[2] = arc[at + 2];
            sideways(dx, dy, dz, random);
            float bx = (along > 1e-6f ? dx / along : 1) + SIDE[0] * FORK_BEND;
            float by = (along > 1e-6f ? dy / along : 0) + SIDE[1] * FORK_BEND;
            float bz = (along > 1e-6f ? dz / along : 0) + SIDE[2] * FORK_BEND;
            float bend = (float) Math.sqrt(bx * bx + by * by + bz * bz);
            float length = minFork + random.nextFloat() * (maxFork - minFork);
            int tip = (FORK_POINTS - 1) * 3;
            fork[tip] = fork[0] + bx / bend * length;
            fork[tip + 1] = fork[1] + by / bend * length;
            fork[tip + 2] = fork[2] + bz / bend * length;
            displace(fork, FORK_LEVELS, roughness, random);
        }
        brightness = dimmest + random.nextFloat() * (1 - dimmest);
    }

    private static void displace(float[] points, int levels, float roughness, Random random) {
        int last = 1 << levels;
        for (int level = 0; level < levels; level++) {
            int half = last >> (level + 1);
            for (int middle = half; middle < last; middle += 2 * half) {
                int a = (middle - half) * 3;
                int b = (middle + half) * 3;
                int m = middle * 3;
                float dx = points[b] - points[a];
                float dy = points[b + 1] - points[a + 1];
                float dz = points[b + 2] - points[a + 2];
                float push = (random.nextFloat() * 2 - 1) * roughness * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                sideways(dx, dy, dz, random);
                points[m] = (points[a] + points[b]) / 2 + SIDE[0] * push;
                points[m + 1] = (points[a + 1] + points[b + 1]) / 2 + SIDE[1] * push;
                points[m + 2] = (points[a + 2] + points[b + 2]) / 2 + SIDE[2] * push;
            }
        }
    }

    /** A random unit vector square to the given one into {@link #SIDE}, or nothing when none is found. */
    private static void sideways(float x, float y, float z, Random random) {
        float squared = Math.max(x * x + y * y + z * z, 1e-12f);
        for (int attempt = 0; attempt < 8; attempt++) {
            float gx = (float) random.nextGaussian();
            float gy = (float) random.nextGaussian();
            float gz = (float) random.nextGaussian();
            float along = (gx * x + gy * y + gz * z) / squared;
            gx -= x * along;
            gy -= y * along;
            gz -= z * along;
            float length = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
            if (length > 1e-3f) {
                SIDE[0] = gx / length;
                SIDE[1] = gy / length;
                SIDE[2] = gz / length;
                return;
            }
        }
        SIDE[0] = SIDE[1] = SIDE[2] = 0;
    }
}
