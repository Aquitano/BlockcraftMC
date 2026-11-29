package me.blockcraft.sternenfront.game;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DropshipLandingTest {

    private static DropshipLanding.Settings settings(String landing) {
        var config = new YamlConfiguration();
        try {
            config.loadFromString("presentation:\n  landing: " + landing + "\n");
        } catch (InvalidConfigurationException failure) {
            throw new IllegalArgumentException(failure);
        }
        return DropshipLanding.Settings.from(config);
    }

    @Test
    public void ridersAreSetDownOnlyOnTheGroundWithTheDoorsOpen() {
        var landing = settings("{enabled: true, height: 16, glide: 4, descent-ticks: 30, door-ticks: 20, settle-ticks: 4, lift-ticks: 20, share-ticks: 10}").craft();
        assertEquals(10, landing.doorsOpenAt());
        assertEquals(1.0, landing.descended(30), 0);
        assertEquals(34, landing.releaseAt());
        assertEquals(54, landing.endAt());
        assertEquals(0.0, landing.climbed(landing.releaseAt()), 0);
    }

    @Test
    public void teammatesBoardOnlyWhileTheDoorsAreShut() {
        var landing = settings("{enabled: true, height: 16, glide: 4, descent-ticks: 30, door-ticks: 25, settle-ticks: 4, lift-ticks: 20, share-ticks: 10}").craft();
        assertTrue(landing.boardable(4));
        assertFalse(landing.boardable(5));
    }

    @Test
    public void theDescentFitsOneMoveTheClientDraws() {
        var landing = settings("{enabled: true, height: 16, glide: 4, descent-ticks: 200, door-ticks: 300, settle-ticks: 4, lift-ticks: 20, share-ticks: 10}").craft();
        assertEquals(59, landing.descentTicks());
        assertEquals(59, landing.doorTicks());
    }

    @Test
    public void aRoundsFirstDeploymentComesInByItsOwnStyleAndTheRestByWeight() {
        var landing = settings("{enabled: true, descent-ticks: 30, styles: {craft: 0, drop: 1, arrival: 0}, first-style: craft}");
        var random = new Random(1);
        assertEquals(DropshipLanding.Style.CRAFT, landing.pick(true, random));
        for (int deployment = 0; deployment < 20; deployment++) {
            assertEquals(DropshipLanding.Style.DROP, landing.pick(false, random));
        }
        assertEquals(DropshipLanding.Style.ARRIVAL, settings("{enabled: true, descent-ticks: 30}").pick(true, random));
    }
}
