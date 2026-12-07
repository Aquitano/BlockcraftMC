package me.blockcraft.zombies.arena;

import org.bukkit.Location;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;

/**
 * Where a map's quest happens, from the {@code quest} section of its arena file: the freight lift down to the boss, the
 * door that opens only if the quest has to end without its boss, the wall the boss breaks out of its {@code chamber},
 * which fills with rubble once it is out, the floor in {@code front} of that wall, where its breakout charge aims, the
 * gallery stairs that charge brings down, and where its parts may lie.
 */
public record QuestSpots(Lift lift, String gate, BlockBox wall, BlockBox chamber, Location front, Location bossSpawn, Location charge,
                         List<BlockBox> galleryStairs, Location arenaCenter, List<Spot> parts) {

    /**
     * The lift: fighters on the {@code shaft}'s footprint at {@code top} ride the {@code grate} and its {@code hoist} down
     * to {@code bottom}, then walk the {@code tunnel} onto the boss's floor, whose {@code rubble} closes behind them at
     * the floor's {@code exit}. The lever post at {@code controls} repairs and starts it.
     */
    public record Lift(BlockBox shaft, BlockBox grate, BlockBox hoist, Location top, Location bottom, Location controls,
                       BlockBox tunnel, BlockBox rubble, Location exit) { }

    /** Where a part may float, in the room a fighter has to open to reach it. */
    public record Spot(String room, Location location) { }

    public QuestSpots {
        galleryStairs = List.copyOf(galleryStairs);
        parts = List.copyOf(parts);
    }

    /** Every block the quest may break, which the arena puts back as it does its doors. */
    public List<BlockBox> broken() {
        return Stream.concat(Stream.of(wall, lift.grate(), lift.hoist(), lift.rubble()), galleryStairs.stream()).toList();
    }

    /** Whether {@code body} reaches into the boss's chamber or the opening its breakout leaves in the wall. */
    public boolean inChamber(BoundingBox body) {
        return body.overlaps(wall.bounds()) || body.overlaps(chamber.bounds());
    }

    /** {@code count} of the spots, each in a room of its own while rooms are left to draw from. */
    public List<Spot> draw(int count, RandomGenerator random) {
        var shuffled = new ArrayList<>(parts);
        Collections.shuffle(shuffled, random);
        var drawn = new ArrayList<Spot>();
        var rooms = new HashSet<String>();
        shuffled.stream().filter(spot -> rooms.add(spot.room())).limit(count).forEach(drawn::add);
        shuffled.stream().filter(spot -> !drawn.contains(spot)).limit(count - drawn.size()).forEach(drawn::add);
        return List.copyOf(drawn);
    }
}
