package me.blockcraft.zombies.config;

import me.blockcraft.api.game.GameConfig;
import me.blockcraft.zombies.game.Difficulty;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.Perk;
import me.blockcraft.zombies.game.QuestPart;
import me.blockcraft.zombies.game.WaveEvent;
import me.blockcraft.zombies.game.WavePlan;
import me.blockcraft.zombies.game.Weapon;
import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.zombies.game.boss.FollowUp;
import me.blockcraft.zombies.game.boss.Move;
import me.blockcraft.zombies.game.boss.Span;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.Assert.*;

public class ZombiesConfigTest {

    @Test
    public void bundledRulesSupportSoloAndDefineEveryPurchasableWeaponAndEnemy() {
        var yaml = bundled();
        var config = ZombiesConfig.from(yaml);
        assertEquals(1, GameConfig.from(yaml, 1).minPlayers());
        assertEquals(2, GameConfig.from(yaml).minPlayers());
        assertEquals(4, config.maxPlayers());
        assertEquals(Weapon.values().length, config.guns().size());
        assertEquals(Perk.values().length, config.perks().size());
        assertEquals(EnemyKind.values().length, config.enemies().size());
        assertEquals(WaveEvent.Kind.values().length, config.events().weights().size());
        assertEquals(20, config.waves().total());
        assertTrue(config.bleedTicks() > config.reviveTicks());
    }

    @Test
    public void bundledMixShiftsFromWalkersToSpecialsAndKeepsHoundsToTheirOwnWaves() {
        var config = ZombiesConfig.from(bundled());
        assertEquals(1, share(config, 1, EnemyKind.WALKER), 0);
        assertTrue(share(config, config.waves().total(), EnemyKind.WALKER) < share(config, 10, EnemyKind.WALKER));
        for (int wave = 1; wave <= config.waves().total(); wave++) {
            assertEquals(0, share(config, wave, EnemyKind.HELLHOUND), 0);
            assertFalse(config.mix(wave).containsKey(EnemyKind.INFERNO));
        }
    }

    @Test
    public void eventsStartAtTheirFirstWaveAndSkipBossAndHoundWaves() {
        var config = ZombiesConfig.from(bundled());
        var events = config.events();
        assertTrue(events.choices(WavePlan.forSquad(events.fromWave() - 1, 1, config.waves()), true, 5).isEmpty());
        assertEquals(WaveEvent.Kind.values().length, events.choices(WavePlan.forSquad(events.fromWave(), 1, config.waves()), true, 5).size());
        for (int wave = events.fromWave(); wave <= config.waves().total(); wave++) {
            var plan = WavePlan.forSquad(wave, 1, config.waves());
            assertEquals(plan.boss() || plan.hounds(), events.choices(plan, true, 5).isEmpty());
        }
    }

    @Test
    public void powerOutageNeedsBoughtPowerAndToxicFogASecondOpenRoom() {
        var config = ZombiesConfig.from(bundled());
        var plan = WavePlan.forSquad(config.events().fromWave(), 1, config.waves());
        assertEquals(Set.of(WaveEvent.Kind.BLOOD_MOON, WaveEvent.Kind.BOUNTY), config.events().choices(plan, false, 1).keySet());
        assertTrue(config.events().choices(plan, true, 1).containsKey(WaveEvent.Kind.POWER_OUTAGE));
        assertTrue(config.events().choices(plan, false, 2).containsKey(WaveEvent.Kind.TOXIC_FOG));
    }

    @Test
    public void disablingPresentationLeavesOutageAndReviveRulesUnchanged() {
        var yaml = bundled();
        var original = ZombiesConfig.from(yaml);
        assertTrue(original.presentation().enabled());
        yaml.set("presentation.enabled", false);
        yaml.set("presentation.outage-accent-ticks", -1);
        yaml.set("presentation.recovery-ticks", 0);
        yaml.set("presentation.ring-points", 10000);
        yaml.set("presentation.outage-ambient-ticks", 0);
        var disabled = ZombiesConfig.from(yaml);
        assertFalse(disabled.presentation().enabled());
        assertEquals(0, disabled.presentation().outageAccentTicks());
        assertEquals(0, disabled.presentation().recoveryTicks());
        assertEquals(32, disabled.presentation().ringPoints());
        assertEquals(20, disabled.presentation().ambientTicks());
        assertEquals(original.events().powerOutage(), disabled.events().powerOutage());
        assertEquals(original.reviveTicks(), disabled.reviveTicks());
        assertEquals(original.protectionTicks(), disabled.protectionTicks());
    }

    @Test
    public void bundledSpecialsJoinTheMixOneAtATimeFromWaveSix() {
        var config = ZombiesConfig.from(bundled());
        var specials = List.of(EnemyKind.CRAWLER, EnemyKind.SHIELD_BEARER, EnemyKind.FROST, EnemyKind.ARSONIST,
                EnemyKind.ELECTRIC, EnemyKind.BREEDER, EnemyKind.SHADOW);
        int previous = 4;
        for (var kind : specials) {
            int first = config.enemies().get(kind).firstWave();
            assertTrue(kind + " joins at " + first, first >= previous + 2 && first <= 24);
            assertEquals(0, config.mix(first - 1).get(kind), 0);
            assertTrue(share(config, first, kind) > 0);
            previous = first;
        }
    }

    @Test
    public void theInfernoFightsInTwoPhasesGrowingWithTheWaveAndABrokenMovesetStopsTheStart() {
        var yaml = bundled();
        var inferno = ZombiesConfig.from(yaml).bosses().get(EnemyKind.INFERNO);
        assertEquals(1, inferno.phaseAt(0.6));
        assertEquals(2, inferno.phaseAt(0.5));
        assertTrue(inferno.teamHealth().isEmpty());
        yaml.set("bosses.inferno.phases.2.roar", "missing");
        assertThrows(IllegalStateException.class, () -> ZombiesConfig.from(yaml));
        yaml.set("bosses.inferno.phases.2.roar", "roar");
        yaml.set("bosses.inferno.moves.leap.phases", List.of(1, 3));
        assertThrows(IllegalStateException.class, () -> ZombiesConfig.from(yaml));
    }

    @Test
    public void exemplar7FightsInThreePhasesByTeamSizeAndNeverJoinsTheMix() {
        var config = ZombiesConfig.from(bundled());
        var exemplar = config.bosses().get(EnemyKind.EXEMPLAR7);
        assertEquals(1, exemplar.phaseAt(0.71));
        assertEquals(2, exemplar.phaseAt(0.7));
        assertEquals(3, exemplar.phaseAt(0.35));
        assertEquals(1.35, exemplar.teamFactor(2), 1e-9);
        assertEquals(2.0, exemplar.teamFactor(6), 1e-9);
        assertEquals(20, config.enemies().get(EnemyKind.EXEMPLAR7).damage(), 1e-9);
        assertEquals(0.55, exemplar.maxHit(), 1e-9);
        assertEquals(0.55, config.bosses().get(EnemyKind.INFERNO).maxHit(), 1e-9);
        assertFalse(config.mix(config.waves().total()).containsKey(EnemyKind.EXEMPLAR7));
        for (var move : exemplar.moves().values()) {
            assertTrue(move.id() + " hits for more than 55 % at once", move.damage() <= 0.55);
        }
    }

    @Test
    public void exemplar7StringsItsMovesAndPhaseThreeAddsTheThrowAndASecondWave() {
        var exemplar = ZombiesConfig.from(bundled()).bosses().get(EnemyKind.EXEMPLAR7);
        var moves = exemplar.moves();
        var doubled = moves.get("double").followUps();
        assertEquals(List.of("lunge", "pound"), doubled.stream().map(FollowUp::move).toList());
        assertEquals(new FollowUp.When.Dodged(), doubled.getFirst().when());
        assertEquals(new Span(3, 9), doubled.get(1).delay());
        assertEquals(new Span(20, 44), moves.get("overhead").timing().windup());
        assertEquals("backhand", moves.get("feint").feint().orElseThrow().into());
        assertTrue(exemplar.followUps(moves.get("lunge"), 2).isEmpty());
        assertEquals(new FollowUp.When.Holding(), exemplar.followUps(moves.get("lunge"), 3).getFirst().when());
        assertEquals("wave", exemplar.followUps(moves.get("flare"), 3).getFirst().move());
        assertEquals(Set.of(2, 3), moves.get("wave").pick().phases());
        assertTrue(exemplar.followUps(moves.get("wave"), 2).isEmpty());
        assertEquals("wave_echo", exemplar.followUps(moves.get("wave"), 3).getFirst().move());
        assertEquals(new Move.Shape.Shockwave(30, Optional.of("minecraft:entity.ravager.roar")), moves.get("wave").shape());
        assertEquals(1, exemplar.phase(3).combo(), 0);
        assertEquals(Optional.of(new Span(3, 12)), exemplar.phase(3).delay());
    }

    @Test
    public void exemplar7GrowsGentlyWithTheTeamAndHarderDifficultiesPressWithDamageAndTempoMoreThanHealth() {
        var config = ZombiesConfig.from(bundled());
        var exemplar = config.bosses().get(EnemyKind.EXEMPLAR7);
        double base = config.enemies().get(EnemyKind.EXEMPLAR7).health();
        double[] normal = {12000, 16200, 20400, 24000};
        for (int fighters = 1; fighters <= 4; fighters++) {
            assertEquals(normal[fighters - 1], exemplar.health(base, fighters, Difficulty.NORMAL), 1e-6);
        }
        assertEquals(26400, exemplar.health(base, 4, Difficulty.NIGHTMARE), 1e-6);
        assertEquals(BossSpec.Pressure.NONE, exemplar.pressure(Difficulty.NORMAL));
        for (var difficulty : List.of(Difficulty.HARD, Difficulty.NIGHTMARE)) {
            var pressure = exemplar.pressure(difficulty);
            assertTrue(difficulty.key(), pressure.damage() > pressure.health() && pressure.windup() < 1 && pressure.pause() < 1);
        }
        assertEquals(BossSpec.Pressure.NONE, config.bosses().get(EnemyKind.INFERNO).pressure(Difficulty.NIGHTMARE));
    }

    @Test
    public void aBrokenStringFeintOrClipStopsTheStart() {
        for (var broken : List.<Consumer<YamlConfiguration>>of(
                yaml -> yaml.set("bosses.exemplar7.moves.double.follow-ups.missing.delay", "4to8"),
                yaml -> yaml.set("bosses.exemplar7.moves.double.follow-ups.pound.when", "sometimes"),
                yaml -> yaml.set("bosses.exemplar7.phases.3.follow-ups.lunge.missing.when", "holding"),
                yaml -> yaml.set("bosses.exemplar7.moves.overhead.windup-ticks", "44to20"),
                yaml -> yaml.set("bosses.exemplar7.moves.feint.feint.at-ticks", 20),
                yaml -> yaml.set("bosses.exemplar7.moves.knuckle.clip-lead-ticks", 61),
                yaml -> yaml.set("bosses.exemplar7.moves.knuckle.clip-lead-ticks", null),
                yaml -> yaml.set("bosses.exemplar7.moves.pound.follow-ups.double.delay", "4to8"),
                yaml -> yaml.set("bosses.exemplar7.phases.2.follow-ups.triple_pound.triple.when", "always"),
                yaml -> yaml.set("bosses.inferno.moves.roar.windup-ticks", 3),
                yaml -> yaml.set("bosses.exemplar7.moves.feint.feint.at-ticks", 17),
                yaml -> yaml.set("bosses.exemplar7.footwork.gap-closers", List.of("charge", "missing")),
                yaml -> yaml.set("bosses.exemplar7.team-health", List.of(1, "lots")),
                yaml -> yaml.set("bosses.exemplar7.difficulty.insane.damage", 2))) {
            var yaml = bundled();
            broken.accept(yaml);
            assertThrows(IllegalStateException.class, () -> ZombiesConfig.from(yaml));
        }
    }

    @Test
    public void theQuestNamesAnItemForEveryPartAndAStrangeOneStopsTheStart() {
        var yaml = bundled();
        var quest = ZombiesConfig.from(yaml).quest();
        assertEquals(Set.of(QuestPart.values()), quest.items().keySet());
        assertEquals(150, quest.coins());
        assertEquals(100, quest.countdownTicks());
        assertEquals(40, quest.holdTicks());
        assertEquals(59, quest.glideTicks());
        yaml.set("quest.items.board", "no_such_item");
        assertThrows(IllegalStateException.class, () -> ZombiesConfig.from(yaml));
    }

    private static double share(ZombiesConfig config, int wave, EnemyKind kind) {
        var mix = config.mix(wave);
        return mix.get(kind) / mix.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    private static YamlConfiguration bundled() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(ZombiesConfigTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8));
    }
}
