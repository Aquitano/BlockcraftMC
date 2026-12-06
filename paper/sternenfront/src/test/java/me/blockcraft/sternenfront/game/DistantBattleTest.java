package me.blockcraft.sternenfront.game;

import me.blockcraft.sternenfront.game.DistantBattle.Heard;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DistantBattleTest {

    private static final DistantBattle.Settings SETTINGS = new DistantBattle.Settings(true, 40, 16, 6, 4, 6, 28, 160,
            0.35f, 0.15f, 0.85f, 0.7f);

    private static final List<UUID> TWO_SHOOTERS = List.of(UUID.randomUUID(), UUID.randomUUID());

    private static List<Heard> shots(double x, double z, int count) {
        return shots(x, z, count, TWO_SHOOTERS);
    }

    private static List<Heard> shots(double x, double z, int count, List<UUID> shooters) {
        var shots = new ArrayList<Heard>();
        for (int shot = 0; shot < count; shot++) {
            shots.add(new Heard(x + shot % 3, z + shot % 5, SoundCue.BLASTER_CARBINE,
                    Optional.of(shooters.get(shot % shooters.size()))));
        }
        return shots;
    }

    @Test
    public void touchingCellsMakeOneFightThatSoundsItsBlastOverItsShots() {
        var heard = new ArrayList<>(shots(10, 10, 5));
        heard.addAll(shots(20, 12, 3));
        heard.add(new Heard(22, 14, SoundCue.GRENADE_EXPLODE, Optional.empty()));
        heard.addAll(shots(100, 100, 2));
        var fights = new ArrayList<>(DistantBattle.fights(heard, 16));
        fights.sort(Comparator.comparingDouble(DistantBattle.Fight::x));

        assertEquals(2, fights.size());
        var front = fights.getFirst();
        assertEquals(2, front.cells().size());
        assertEquals(8, front.shots());
        assertEquals(1, front.blasts());
        assertEquals(12, front.activity(4));
        assertEquals(SoundCue.GRENADE_EXPLODE, front.cue());
        assertEquals(SoundCue.BLASTER_CARBINE, fights.getLast().cue());
    }

    @Test
    public void aListenerHearsTheBusiestFightInRangeAndNeverOneTheyAreIn() {
        var heard = new ArrayList<>(shots(0, 0, 20));
        heard.addAll(shots(80, 0, 8));
        heard.addAll(shots(0, 120, 3));
        heard.addAll(shots(0, 600, 40));
        var fights = DistantBattle.fights(heard, 16);

        assertEquals("in the biggest fight, the next one in range", Optional.of(8),
                DistantBattle.pick(fights, 2, 2, SETTINGS).map(DistantBattle.Fight::shots));
        assertEquals("the busiest beats the nearer", Optional.of(20),
                DistantBattle.pick(fights, 45, 0, SETTINGS).map(DistantBattle.Fight::shots));
        assertEquals("a few stray shots are no fight, and one past range is not heard", Optional.empty(),
                DistantBattle.pick(fights, 0, 260, SETTINGS));
    }

    @Test
    public void beingBesideAnyCellOfAFightIsBeingInItHoweverFarItsMiddle() {
        var heard = new ArrayList<>(shots(5, 0, 30));
        heard.addAll(shots(20, 0, 1));
        heard.addAll(shots(36, 0, 1));
        heard.addAll(shots(52, 0, 1));
        var fights = DistantBattle.fights(heard, 16);

        assertEquals(1, fights.size());
        assertTrue(fights.getFirst().distance(70, 2) > SETTINGS.near());
        assertEquals(Optional.empty(), DistantBattle.pick(fights, 70, 2, SETTINGS));
        assertEquals(Optional.of(33), DistantBattle.pick(fights, 90, 2, SETTINGS).map(DistantBattle.Fight::shots));
    }

    @Test
    public void oneShooterAloneIsNoFightHoweverMuchTheyFire() {
        var fights = DistantBattle.fights(shots(5, 5, 30, List.of(UUID.randomUUID())), 16);

        assertEquals(1, fights.getFirst().shooters());
        assertEquals(Optional.empty(), DistantBattle.pick(fights, 90, 5, SETTINGS));
    }

    @Test
    public void aFightSoundsFromTheMiddleOfItsCellsNotFromItsShooters() {
        var heard = new ArrayList<>(shots(1, 1, 10));
        heard.addAll(shots(20, 2, 10));
        var fight = DistantBattle.fights(heard, 16).getFirst();

        assertEquals(16, fight.x(), 1e-9);
        assertEquals(8, fight.z(), 1e-9);
    }

    @Test
    public void aFartherFightIsQuieterAndLower() {
        assertEquals(0.35f, SETTINGS.volume(10), 1e-6);
        assertEquals(0.25f, SETTINGS.volume(94), 1e-6);
        assertEquals(0.15f, SETTINGS.volume(500), 1e-6);
        assertTrue(SETTINGS.pitch(150) < SETTINGS.pitch(40));
    }
}
