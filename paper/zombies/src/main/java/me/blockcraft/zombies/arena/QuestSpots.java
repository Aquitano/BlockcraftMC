package me.blockcraft.zombies.arena;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Where a map's quest happens, from the {@code quest} section of its arena file: the freight lift down to the boss, the
 * door the rest of the team follows through, the wall the boss breaks and where its parts may lie. Fighters on the
 * {@code shaft}'s footprint at {@code liftTop} ride down to {@code liftBottom}.
 */
public record QuestSpots(BlockBox shaft, Location liftTop, Location liftBottom, Location controls, String gate,
                         BlockBox wall, Location bossSpawn, Location arenaCenter, List<Spot> parts) {

    /** Where a part may float, in the room a fighter has to open to reach it. */
    public record Spot(String room, Location location) { }

    public QuestSpots {
        parts = List.copyOf(parts);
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
