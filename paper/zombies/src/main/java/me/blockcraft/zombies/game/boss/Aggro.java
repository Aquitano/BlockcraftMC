package me.blockcraft.zombies.game.boss;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * Whom a boss goes for: each fighter it may reach scores by their share of the damage it took lately, by how close they
 * stand and by chance, and the highest score is its target.
 */
public final class Aggro {

    /** Weights of the share of damage over the last {@code windowTicks}, of closeness within {@code range}, and of chance. */
    public record Rules(double damage, double proximity, double chance, int windowTicks, double range) { }

    record Candidate(UUID id, double distance) { }

    private record Dealt(UUID by, int tick, double amount) { }

    private final Rules rules;
    private final Deque<Dealt> dealt = new ArrayDeque<>();
    private double total;

    Aggro(Rules rules) {
        this.rules = rules;
    }

    void dealt(UUID by, double amount, int tick) {
        forget(tick);
        if (amount > 0) {
            dealt.addLast(new Dealt(by, tick, amount));
            total += amount;
        }
    }

    /** {@code rolls} gives each candidate its own random number in [0, 1). */
    Optional<UUID> pick(List<Candidate> candidates, int tick, DoubleSupplier rolls) {
        forget(tick);
        Candidate best = null;
        double highest = Double.NEGATIVE_INFINITY;
        for (var candidate : candidates) {
            double score = rules.damage() * share(candidate.id())
                    + rules.proximity() * (1 - Math.min(1, candidate.distance() / rules.range()))
                    + rules.chance() * rolls.getAsDouble();
            if (score > highest) {
                highest = score;
                best = candidate;
            }
        }
        return Optional.ofNullable(best).map(Candidate::id);
    }

    /** The share of the damage over the window that {@code id} dealt. */
    double share(UUID id) {
        if (total <= 0) {
            return 0;
        }
        double theirs = 0;
        for (var each : dealt) {
            if (each.by().equals(id)) {
                theirs += each.amount();
            }
        }
        return theirs / total;
    }

    private void forget(int tick) {
        while (!dealt.isEmpty() && tick - dealt.peekFirst().tick() >= rules.windowTicks()) {
            total -= dealt.removeFirst().amount();
        }
        if (dealt.isEmpty()) {
            total = 0;
        }
    }
}
