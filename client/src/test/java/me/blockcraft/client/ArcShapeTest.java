package me.blockcraft.client;

import org.junit.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ArcShapeTest {

    private static final float ROUGHNESS = 0.25f;

    @Test
    public void anArcKeepsItsEndsAndStaysNearItsLine() {
        var shape = new ArcShape();
        shape.reshape(new Random(4), ROUGHNESS, 0.1f, 0.2f, 0.6f);
        int last = (ArcShape.POINTS - 1) * 3;
        assertArrayEquals(new float[] {0, 0, 0}, Arrays.copyOfRange(shape.arc, 0, 3), 0);
        assertArrayEquals(new float[] {1, 0, 0}, Arrays.copyOfRange(shape.arc, last, last + 3), 0);
        boolean bent = false;
        for (int point = 0; point <= last; point += 3) {
            double off = Math.hypot(shape.arc[point + 1], shape.arc[point + 2]);
            assertTrue(off <= 2 * ROUGHNESS);
            bent |= off > 0.01;
        }
        assertTrue(bent);
        assertTrue(shape.brightness >= 0.6f && shape.brightness <= 1);
    }

    @Test
    public void forksSplitOffAnInnerPointOfTheArcWithinTheirLength() {
        var shape = new ArcShape();
        shape.reshape(new Random(7), ROUGHNESS, 0.1f, 0.2f, 0.6f);
        assertTrue(shape.forkCount >= 1 && shape.forkCount <= ArcShape.MAX_FORKS);
        for (int index = 0; index < shape.forkCount; index++) {
            var fork = shape.forks[index];
            boolean rooted = false;
            for (int point = 3; point < (ArcShape.POINTS - 1) * 3; point += 3) {
                rooted |= Arrays.equals(Arrays.copyOfRange(fork, 0, 3), Arrays.copyOfRange(shape.arc, point, point + 3));
            }
            assertTrue(rooted);
            int tip = (ArcShape.FORK_POINTS - 1) * 3;
            double length = Math.sqrt(Math.pow(fork[tip] - fork[0], 2) + Math.pow(fork[tip + 1] - fork[1], 2)
                    + Math.pow(fork[tip + 2] - fork[2], 2));
            assertTrue(length >= 0.1 - 1e-5 && length <= 0.2 + 1e-5);
        }
    }

    @Test
    public void theSameSeedDrawsTheSameShape() {
        var first = new ArcShape();
        var second = new ArcShape();
        first.reshape(new Random(9), ROUGHNESS, 0.1f, 0.2f, 0.6f);
        second.reshape(new Random(9), ROUGHNESS, 0.1f, 0.2f, 0.6f);
        assertArrayEquals(first.arc, second.arc, 0);
        assertEquals(first.forkCount, second.forkCount);
    }
}
