package me.blockcraft.sternenfront.combat;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LungeTest {

    private static final double STONE = 0.6;

    @Test
    public void theVelocitySlidesThePlayerExactlyTheRoomUnderGroundFriction() {
        var facing = new Vector(0, 0, 1);
        var velocity = Lunge.velocity(facing, 0.8, STONE);
        double travelled = 0;
        for (int tick = 0; tick < 200; tick++) {
            travelled += velocity.getZ();
            velocity.multiply(STONE * 0.91);
        }
        assertEquals(0.8, travelled, 1e-9);
    }

    @Test
    public void theStepStopsAtTheLastClearSpot() {
        var body = new BoundingBox(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
        var facing = new Vector(0, 0, 1);
        assertEquals(1.1, Lunge.room(body, facing, 1.1, box -> true), 1e-9);
        assertEquals(0.5, Lunge.room(body, facing, 1.1, box -> box.getMaxZ() < 0.9), 1e-9);
        assertEquals(0, Lunge.room(body, facing, 1.1, box -> false), 1e-9);
    }
}
