package me.blockcraft.zombies.game;

import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import me.blockcraft.zombies.arena.BlockBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/** Blocks that give way one stage after another over {@code ticks}, those nearest to where it began first. */
final class Collapse {

    private final List<List<BlockPosition>> stages;
    private final int start;
    private final int ticks;
    private int next;

    Collapse(List<List<BlockPosition>> stages, int ticks, int tick) {
        this.stages = List.copyOf(stages);
        this.ticks = ticks;
        this.start = tick;
    }

    /**
     * The cells of {@code boxes} that {@code standing} holds, in {@code count} stages by their distance from {@code from}:
     * the nearest in the first, the farthest in the last, and a stage stays empty where no cell lies at its distance.
     */
    static List<List<BlockPosition>> stages(Collection<BlockBox> boxes, Predicate<BlockPosition> standing, Vector from, int count) {
        var cells = new LinkedHashSet<BlockPosition>();
        for (var box : boxes) {
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    for (int z = box.minZ(); z <= box.maxZ(); z++) {
                        var cell = Position.block(x, y, z);
                        if (standing.test(cell)) {
                            cells.add(cell);
                        }
                    }
                }
            }
        }
        var stages = IntStream.range(0, Math.max(1, count)).<List<BlockPosition>>mapToObj(ignored -> new ArrayList<>()).toList();
        double nearest = cells.stream().mapToDouble(cell -> distance(cell, from)).min().orElse(0);
        double farthest = cells.stream().mapToDouble(cell -> distance(cell, from)).max().orElse(0);
        for (var cell : cells) {
            double share = farthest > nearest ? (distance(cell, from) - nearest) / (farthest - nearest) : 0;
            stages.get((int) Math.min(stages.size() - 1, share * stages.size())).add(cell);
        }
        return stages.stream().map(List::copyOf).toList();
    }

    /** The cells of every stage due by {@code tick} that were not given yet. */
    List<BlockPosition> due(int tick) {
        var due = new ArrayList<BlockPosition>();
        while (next < stages.size() && tick >= start + (stages.size() == 1 ? 0 : ticks * next / (stages.size() - 1))) {
            due.addAll(stages.get(next++));
        }
        return due;
    }

    boolean done() {
        return next >= stages.size();
    }

    int endsAt() {
        return start + ticks;
    }

    List<BlockPosition> cells() {
        return stages.stream().flatMap(List::stream).toList();
    }

    private static double distance(BlockPosition cell, Vector from) {
        return cell.toCenter().toVector().distance(from);
    }
}
