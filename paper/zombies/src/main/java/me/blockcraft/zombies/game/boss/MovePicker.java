package me.blockcraft.zombies.game.boss;

import java.util.Collection;
import java.util.Optional;

/** Picks a boss's next move by weight among those that fit its phase and its target's distance, never one three times running. */
public final class MovePicker {

    private String last = "";
    private int streak;

    /**
     * {@code roll} is a random number in [0, 1). A {@code chained} move follows another at once and is never the same
     * one; otherwise the move just played twice in a row sits out, unless nothing else fits.
     */
    public Optional<Move> pick(Collection<Move> moves, int phase, double distance, boolean chained, double roll) {
        var fitting = moves.stream().filter(move -> move.fits(phase, distance)).toList();
        var fresh = fitting.stream().filter(move -> !move.id().equals(last) || !chained && streak < 2).toList();
        var choices = fresh.isEmpty() && !chained ? fitting : fresh;
        double total = choices.stream().mapToDouble(Move::weight).sum();
        double left = roll * total;
        for (var move : choices) {
            left -= move.weight();
            if (left < 0) {
                return Optional.of(move);
            }
        }
        return choices.isEmpty() ? Optional.empty() : Optional.of(choices.getLast());
    }

    public void picked(Move move) {
        streak = move.id().equals(last) ? streak + 1 : 1;
        last = move.id();
    }
}
