package me.blockcraft.zombies.config;

import me.blockcraft.common.message.Messages;
import me.blockcraft.zombies.game.Boon;
import me.blockcraft.zombies.game.Difficulty;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.WaveEvent;
import me.blockcraft.zombies.game.WavePlan;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

import static org.junit.Assert.*;

public class RunRulesTest {

    @Test
    public void aDifficultyAndASituationMultiplyTheirFactorsAndAddTheirWeights() {
        var hard = new RunRules(1.5, 1.2, 0.8, 2, 2, Map.of(WaveEvent.Kind.BOUNTY, 3.0), Map.of(EnemyKind.TANK, 1.0), 1, 0.5, 1, 1.5);
        var armored = new RunRules(1, 1, 1, 1, 1, Map.of(), Map.of(EnemyKind.TANK, 2.0), 0.5, 1, 1.2, 1);
        var both = hard.and(armored);
        assertEquals(3, both.specialsEarlier());
        assertEquals(3.0, both.kinds().get(EnemyKind.TANK), 0);
        assertEquals(3.0, both.eventWeight(WaveEvent.Kind.BOUNTY), 0);
        assertEquals(1.0, both.eventWeight(WaveEvent.Kind.BLOOD_MOON), 0);
        assertEquals(0.5, both.reserve(), 0);
        assertEquals(1.2, both.gold(), 0);

        var plan = both.adjust(new WavePlan(5, 20, 10, 2, 1, false, false), 1);
        assertEquals(new WavePlan(5, 20, 8, 3, 1.2, false, false), plan);
        assertEquals(9, both.adjust(new WavePlan(5, 20, 10, 2, 1, false, false), 9).spawnTicks());
    }

    @Test
    public void bundledSituationsShiftTheMixAndEveryChoiceHasItsTexts() {
        var config = ZombiesConfig.from(YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/config.yml")), StandardCharsets.UTF_8)));
        var messages = Messages.load(Path.of("/nonexistent-run-rules-test"), () -> getClass().getResourceAsStream("/messages.yml"));
        assertEquals(RunRules.NONE, config.difficulties().get(Difficulty.NORMAL));
        for (var difficulty : Difficulty.values()) {
            assertTrue(difficulty.key(), messages.has("difficulty." + difficulty.key() + ".short"));
        }
        assertFalse(config.situations().isEmpty());
        config.situations().keySet().forEach(key -> assertTrue(key, messages.has("situation." + key + ".short")));
        for (var boon : Boon.values()) {
            assertTrue(boon.key(), messages.has("boon." + boon.key() + ".line"));
        }

        int crawlerWave = config.enemies().get(EnemyKind.CRAWLER).firstWave();
        var brood = config.situations().get("early_brood");
        assertEquals(0, config.mix(crawlerWave - 1).get(EnemyKind.CRAWLER), 0);
        assertTrue(config.mix(crawlerWave - brood.specialsEarlier(), brood).get(EnemyKind.CRAWLER) > 0);
        var hounds = config.situations().get("pack_hunt");
        int houndWave = config.enemies().get(EnemyKind.HELLHOUND).firstWave();
        assertEquals(0, config.mix(houndWave, RunRules.NONE).get(EnemyKind.HELLHOUND), 0);
        assertTrue(config.mix(houndWave, hounds).get(EnemyKind.HELLHOUND) > 0);
    }
}
