package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.EnemyKind;
import org.bukkit.Material;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;

import static org.junit.Assert.*;

public class MovePickerTest {

    private static final Move SWEEP = move("sweep", Set.of(1, 2), 0, 5, 0);
    private static final Move SLAM = move("slam", Set.of(1, 2), 0, 5, 0);
    private static final Move LEAP = move("leap", Set.of(1, 2), 5, 16, 0);
    private static final Move FURY = move("fury", Set.of(2), 0, 16, 0);
    private static final Move ROAR = move("roar", Set.of(), 0, 100, 0);
    private static final List<Move> MOVES = List.of(SWEEP, SLAM, LEAP, FURY, ROAR);

    @Test
    public void onlyMovesOfThePhaseThatReachTheTargetArePicked() {
        var picker = new MovePicker();
        for (double roll = 0; roll < 1; roll += 0.05) {
            var close = picker.pick(MOVES, fitting(1, 3), 0, false, roll).orElseThrow();
            assertTrue(close == SWEEP || close == SLAM);
            assertEquals(LEAP, picker.pick(MOVES, fitting(1, 10), 0, false, roll).orElseThrow());
        }
        assertEquals(Optional.of(FURY), picker.pick(MOVES, fitting(2, 10), 0, false, 0.99));
        assertTrue(picker.pick(MOVES, fitting(1, 30), 0, false, 0.5).isEmpty());
    }

    @Test
    public void noMoveComesThreeTimesRunningWhileAnotherFitsAndALinkNeverRepeatsTheMoveItFollows() {
        var picker = new MovePicker();
        picker.picked(SWEEP, 0);
        assertEquals(Optional.of(SWEEP), picker.pick(MOVES, fitting(1, 3), 0, false, 0));
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(Optional.of(SLAM), picker.pick(MOVES, fitting(1, 3), 0, true, roll));
        }
        picker.picked(SWEEP, 0);
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(Optional.of(SLAM), picker.pick(MOVES, fitting(1, 3), 0, false, roll));
        }
        picker.picked(LEAP, 0);
        picker.picked(LEAP, 0);
        assertEquals(Optional.of(LEAP), picker.pick(MOVES, fitting(1, 10), 0, false, 0.5));
        assertTrue(picker.pick(MOVES, fitting(1, 10), 0, true, 0.5).isEmpty());
    }

    @Test
    public void aMoveSitsOutItsCooldownAndAWeightBoostTipsThePick() {
        var picker = new MovePicker();
        var quick = move("quick", Set.of(1), 0, 5, 40);
        var moves = List.of(quick, SLAM);
        picker.picked(quick, 100);
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(Optional.of(SLAM), picker.pick(moves, fitting(1, 3), 139, false, roll));
        }
        ToDoubleFunction<Move> boosted = move -> move == quick ? 9 : 1;
        assertEquals(Optional.of(quick), picker.pick(moves, boosted, 140, false, 0.85));
    }

    @Test
    public void aBossThatCannotWalkUpReachesOffItsFloorWhateverTheRangeElseRoarsUnlessTheRoarCallsAdds() {
        var picker = new MovePicker();
        var orb = move("orb", new Move.Shape.Projectile(0.4, 2, Material.SLIME_BALL, 1, 0), Set.of(2), 8, 30);
        var jump = move("jump", new Move.Shape.Leap(3, 4), Set.of(2), 6, 18);
        var roar = move("roar", new Move.Shape.Roar(6, Map.of(), 0), Set.of(), 0, 100);
        var brood = move("brood", new Move.Shape.Roar(6, Map.of(EnemyKind.CRAWLER, 6), 0), Set.of(), 0, 100);
        var moves = List.of(SLAM, orb, jump, roar);
        for (double roll = 0; roll < 1; roll += 0.05) {
            var reaching = picker.reach(moves, 2, Optional.of(roar), 0, roll).orElseThrow();
            assertTrue(reaching == orb || reaching == jump);
        }
        assertEquals(Optional.of(roar), picker.reach(moves, 1, Optional.of(roar), 0, 0.5));
        assertTrue(picker.reach(moves, 1, Optional.of(brood), 0, 0.5).isEmpty());
        assertTrue(picker.reach(moves, 1, Optional.empty(), 0, 0.5).isEmpty());
    }

    private static ToDoubleFunction<Move> fitting(int phase, double distance) {
        return move -> move.pick().fits(phase, distance) ? move.pick().weight() : 0;
    }

    private static Move move(String id, Set<Integer> phases, double minRange, double maxRange, int cooldown) {
        return move(id, new Move.Shape.Slam(3, 0), phases, minRange, maxRange, cooldown);
    }

    private static Move move(String id, Move.Shape shape, Set<Integer> phases, double minRange, double maxRange) {
        return move(id, shape, phases, minRange, maxRange, 0);
    }

    private static Move move(String id, Move.Shape shape, Set<Integer> phases, double minRange, double maxRange, int cooldown) {
        return new Move(id, shape, Move.Clips.NONE, new Move.Timing(new Span(20, 20), 4, 20, 20), new Move.Aim(10, 4, 0, 0),
                new Move.Pick(phases.isEmpty() ? 0 : 1, phases, minRange, maxRange, cooldown, 0), 0.3, 0, Optional.empty(), false,
                Optional.empty(), List.of(), Optional.empty());
    }
}
