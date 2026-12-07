package me.blockcraft.sternenfront.combat;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SaberSweepTest {

    @Test
    public void animationHitsEveryEnemyOnceAcrossFramesEvenWhenSeveralRaysCrossThem() {
        var origin = new Location(null, 0, 1.3, 0);
        var sweep = new SaberSweep(origin, Color.BLUE, 10, 3.5, 120, 4, 20, false);
        var targets = new HashMap<UUID, BoundingBox>();
        for (double x : new double[] {-2.4, -0.8, 0.8, 2.4}) {
            targets.put(UUID.randomUUID(), new BoundingBox(x - 0.3, 0, 1.5, x + 0.3, 2, 2.1));
        }
        var hits = new HashMap<UUID, Integer>();
        for (long tick = 20; tick < 24; tick++) {
            assertFalse(sweep.finished());
            for (var ray : sweep.advance(tick)) {
                for (var target : targets.entrySet()) {
                    if (CombatArc.hits(origin.toVector(), ray, target.getValue(), 3.5) && sweep.contact(target.getKey())) {
                        hits.merge(target.getKey(), 1, Integer::sum);
                    }
                }
            }
            assertTrue(sweep.advance(tick).isEmpty());
        }
        assertTrue(sweep.finished());
        assertTrue(sweep.advance(24).isEmpty());
        assertEquals(4, hits.size());
        hits.values().forEach(count -> assertEquals(1, count.intValue()));
    }

    @Test
    public void trailConnectsFramesWithoutAddingAnotherDamageRay() {
        var sweep = new SaberSweep(new Location(null, 0, 1.3, 0), Color.BLUE, 10, 3.5, 120, 4, 20, false);
        assertTrue(sweep.trailStart().isEmpty());
        var first = sweep.advance(20);
        assertEquals(first.getLast(), sweep.trailStart().orElseThrow());
        var second = sweep.advance(21);
        assertFalse(second.contains(first.getLast()));
        assertEquals(second.getLast(), sweep.trailStart().orElseThrow());
    }

    @Test
    public void aHeroWhoRunsIntoReachMidSwingCutsAlongTheClicksHeading() {
        var click = new Location(null, 0, 1.3, 0, 0, 0);
        var sweep = new SaberSweep(click, Color.BLUE, 10, 3.5, 120, 4, 20, false);
        var target = new BoundingBox(-0.3, 0, 4.5, 0.3, 2, 5.1);
        var eye = sweep.origin(new Location(null, 0, 1.3, 2, 90, -30));
        var rays = new ArrayList<Vector>();
        for (long tick = 20; tick < 24; tick++) {
            rays.addAll(sweep.advance(tick));
        }

        assertFalse(rays.stream().anyMatch(ray -> CombatArc.hits(click.toVector(), ray, target, 3.5)));
        assertTrue(rays.stream().anyMatch(ray -> CombatArc.hits(eye.toVector(), ray, target, 3.5)));
        assertEquals(2, eye.getZ(), 1e-9);
        assertEquals(click.getDirection(), eye.getDirection());
    }

    @Test
    public void sweepCannotOutlastTheSwingCooldown() {
        var config = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/config.yml").toFile());
        config.set("combat.melee.swing-ticks", 2);
        config.set("combat.melee.sweep-ticks", 8);
        assertEquals(2, CombatConfig.from(config).sweepTicks());
    }

    @Test
    public void theStanceStartsOnTheSideTheFirstRayCuts() {
        for (boolean reverse : new boolean[] {false, true}) {
            var origin = new Location(null, 0, 1.3, 0, 0, 0);
            var sweep = new SaberSweep(origin, Color.BLUE, 10, 3.5, 120, 4, 20, reverse);
            boolean firstRayLeft = sweep.advance(20).getFirst().getX() > 0;
            assertEquals(firstRayLeft, sweep.stance(20).fromLeft());
            assertEquals(0, sweep.stance(20).elapsed());
            assertEquals(4, sweep.stance(30).elapsed());
        }
    }
}
