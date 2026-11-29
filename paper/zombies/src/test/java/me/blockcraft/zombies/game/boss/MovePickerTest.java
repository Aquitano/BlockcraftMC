package me.blockcraft.zombies.game.boss;

import me.blockcraft.zombies.game.EnemyKind;
import org.bukkit.Material;
import org.junit.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.*;

public class MovePickerTest {

    private static final Move SWEEP = move("sweep", Set.of(1, 2), 0, 5, 1);
    private static final Move SLAM = move("slam", Set.of(1, 2), 0, 5, 1);
    private static final Move LEAP = move("leap", Set.of(1, 2), 5, 16, 1);
    private static final Move FURY = move("fury", Set.of(2), 0, 16, 1);
    private static final Move ROAR = move("roar", Set.of(), 0, 100, 0);
    private static final List<Move> MOVES = List.of(SWEEP, SLAM, LEAP, FURY, ROAR);

    @Test
    public void onlyMovesOfThePhaseThatReachTheTargetArePicked() {
        var picker = new MovePicker();
        for (double roll = 0; roll < 1; roll += 0.05) {
            var close = picker.pick(MOVES, 1, 3, false, roll).orElseThrow();
            assertTrue(close == SWEEP || close == SLAM);
            assertEquals(LEAP, picker.pick(MOVES, 1, 10, false, roll).orElseThrow());
        }
        assertEquals(Optional.of(FURY), picker.pick(MOVES, 2, 10, false, 0.99));
        assertTrue(picker.pick(MOVES, 1, 30, false, 0.5).isEmpty());
    }

    @Test
    public void noMoveComesThreeTimesRunningWhileAnotherFits() {
        var picker = new MovePicker();
        picker.picked(SWEEP);
        assertEquals(Optional.of(SWEEP), picker.pick(MOVES, 1, 3, false, 0));
        picker.picked(SWEEP);
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(Optional.of(SLAM), picker.pick(MOVES, 1, 3, false, roll));
        }
        picker.picked(LEAP);
        picker.picked(LEAP);
        assertEquals(Optional.of(LEAP), picker.pick(MOVES, 1, 10, false, 0.5));
    }

    @Test
    public void aComboNeverRepeatsTheMoveItFollows() {
        var picker = new MovePicker();
        picker.picked(SWEEP);
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(Optional.of(SLAM), picker.pick(MOVES, 1, 3, true, roll));
        }
        picker.picked(LEAP);
        assertTrue(picker.pick(MOVES, 1, 10, true, 0.5).isEmpty());
    }

    @Test
    public void aBossThatCannotWalkUpReachesOffItsFloorWhateverTheRangeElseRoarsUnlessTheRoarCallsAdds() {
        var picker = new MovePicker();
        var orb = move("orb", new Move.Shape.Projectile(0.4, 2, Material.SLIME_BALL, 1), Set.of(2), 8, 30, 1);
        var jump = move("jump", new Move.Shape.Leap(3, 4), Set.of(2), 6, 18, 1);
        var roar = move("roar", new Move.Shape.Roar(6, Optional.empty()), Set.of(), 0, 100, 0);
        var brood = move("brood", new Move.Shape.Roar(6, Optional.of(new Move.Adds(EnemyKind.CRAWLER, 6))), Set.of(), 0, 100, 0);
        var moves = List.of(SLAM, orb, jump, roar);
        for (double roll = 0; roll < 1; roll += 0.05) {
            var reaching = picker.reach(moves, 2, Optional.of(roar), roll).orElseThrow();
            assertTrue(reaching == orb || reaching == jump);
        }
        assertEquals(Optional.of(roar), picker.reach(moves, 1, Optional.of(roar), 0.5));
        assertTrue(picker.reach(moves, 1, Optional.of(brood), 0.5).isEmpty());
        assertTrue(picker.reach(moves, 1, Optional.empty(), 0.5).isEmpty());
    }

    private static Move move(String id, Set<Integer> phases, double minRange, double maxRange, double weight) {
        return move(id, new Move.Shape.Slam(3, 0), phases, minRange, maxRange, weight);
    }

    private static Move move(String id, Move.Shape shape, Set<Integer> phases, double minRange, double maxRange, double weight) {
        return new Move(id, shape, Move.Clips.NONE, 20, 4, 20, 20, 1, 0, weight, phases, minRange, maxRange, Optional.empty());
    }
}
