package me.blockcraft.zombies.game.boss;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToDoubleFunction;

/**
 * Picks a boss's next move by weight: never one three times running, never the move a link follows, and none sooner
 * than its cooldown after it last played.
 */
public final class MovePicker {

    private final Map<String, Integer> readyAt = new HashMap<>();
    private String last = "";
    private int streak;

    /**
     * {@code weight} is how likely each move is now, 0 for one that does not fit; {@code roll} is a random number in
     * [0, 1). A {@code chained} move follows another at once and is never the same one; otherwise the move just played
     * twice in a row sits out, unless nothing else fits.
     */
    public Optional<Move> pick(Collection<Move> moves, ToDoubleFunction<Move> weight, int tick, boolean chained, double roll) {
        var fitting = moves.stream().filter(move -> weight.applyAsDouble(move) > 0 && ready(move, tick)).toList();
        var fresh = fitting.stream().filter(move -> !move.id().equals(last) || !chained && streak < 2).toList();
        var choices = fresh.isEmpty() && !chained ? fitting : fresh;
        double left = roll * choices.stream().mapToDouble(weight).sum();
        for (var move : choices) {
            left -= weight.applyAsDouble(move);
            if (left < 0) {
                return Optional.of(move);
            }
        }
        return choices.isEmpty() ? Optional.empty() : Optional.of(choices.getLast());
    }

    /**
     * For a fighter the boss cannot walk up to: a leap or projectile of the phase, by weight and whatever the distance,
     * else the phase's {@code roar} as long as it calls no adds, which would flood the arena.
     */
    public Optional<Move> reach(Collection<Move> moves, int phase, Optional<Move> roar, int tick, double roll) {
        return pick(moves, move -> (move.shape() instanceof Move.Shape.Leap || move.shape() instanceof Move.Shape.Projectile)
                && move.pick().phases().contains(phase) ? move.pick().weight() : 0, tick, false, roll)
                .or(() -> roar.filter(move -> !(move.shape() instanceof Move.Shape.Roar call && !call.adds().isEmpty())));
    }

    public boolean ready(Move move, int tick) {
        return tick >= readyAt.getOrDefault(move.id(), Integer.MIN_VALUE);
    }

    public void picked(Move move, int tick) {
        streak = move.id().equals(last) ? streak + 1 : 1;
        last = move.id();
        if (move.pick().cooldownTicks() > 0) {
            readyAt.put(move.id(), tick + move.pick().cooldownTicks());
        }
    }
}
