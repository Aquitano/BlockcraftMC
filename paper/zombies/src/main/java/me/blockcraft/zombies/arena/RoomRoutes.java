package me.blockcraft.zombies.arena;

import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The ways between rooms through open doors. Vanilla pathfinding gives up on a long way across a large map and walks
 * to the nearest point it found, so an enemy outside its goal's room heads for the landing behind the next door on the
 * fewest doors' way, and finds a path of its own only within one room. A door that names only the room it unlocks
 * leads to whichever room lies just past it.
 */
public final class RoomRoutes {

    /** Judged above the feet, so a body on a dirt path or a slab in the floor still stands in its room. */
    private static final double BODY_HEIGHT = 0.5;
    private static final int LANDING_REACH = 4;
    private static final int LANDING_DROP = 3;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private record Ends(String start, String end) { }

    private record Side(ArenaMap.Door door, String room) { }

    private record Passage(ArenaMap.Door door, List<String> rooms) { }

    private final Supplier<ArenaMap> arena;
    private final Map<Side, Optional<Vector>> landings = new HashMap<>();
    private final Map<ArenaMap.Door, Optional<Passage>> passages = new HashMap<>();
    private final Map<Ends, Optional<List<Vector>>> ways = new HashMap<>();
    private ArenaMap waysFor;
    private long openedFor = -1;

    public RoomRoutes(Supplier<ArenaMap> arena) {
        this.arena = arena;
    }

    /** Where to walk from {@code from} towards {@code goal}: past the next door, or empty to walk straight there. */
    public Optional<Location> next(Location from, Location goal) {
        return waypoints(from, goal).filter(points -> !points.isEmpty()).map(points -> points.getFirst().toLocation(from.getWorld()));
    }

    /** How far the walk through the doors is; straight where no way through the doors is known. */
    public double length(Location from, Location goal) {
        var points = waypoints(from, goal);
        if (points.isEmpty() || points.get().isEmpty()) {
            return from.distance(goal);
        }
        double length = 0;
        var at = from.toVector();
        for (var point : points.get()) {
            length += at.distance(point);
            at = point;
        }
        return length + at.distance(goal.toVector());
    }

    /** The landings on the fewest doors' way: empty within one room or where a room is unknown, absent without a way. */
    private Optional<List<Vector>> waypoints(Location from, Location goal) {
        var map = arena.get();
        var start = map.roomAt(from.clone().add(0, BODY_HEIGHT, 0));
        var end = map.roomAt(goal.clone().add(0, BODY_HEIGHT, 0));
        if (start.isEmpty() || end.isEmpty() || start.get().id().equals(end.get().id())) {
            return Optional.of(List.of());
        }
        var doors = map.doors();
        long opened = doors.stream().filter(map::opened).count();
        if (map != waysFor || opened != openedFor) {
            ways.clear();
            waysFor = map;
            openedFor = opened;
        }
        return ways.computeIfAbsent(new Ends(start.get().id(), end.get().id()), ends -> search(map, doors, ends));
    }

    private Optional<List<Vector>> search(ArenaMap map, List<ArenaMap.Door> doors, Ends ends) {
        var open = doors.stream().filter(map::opened).map(door -> passage(map, door)).flatMap(Optional::stream).toList();
        var reachedBy = new HashMap<String, Passage>();
        var queue = new ArrayDeque<String>();
        queue.add(ends.start());
        reachedBy.put(ends.start(), null);
        while (!queue.isEmpty() && !reachedBy.containsKey(ends.end())) {
            var room = queue.poll();
            for (var passage : open) {
                if (passage.rooms().contains(room)) {
                    var other = other(passage, room);
                    if (!reachedBy.containsKey(other)) {
                        reachedBy.put(other, passage);
                        queue.add(other);
                    }
                }
            }
        }
        if (!reachedBy.containsKey(ends.end())) {
            return Optional.empty();
        }
        var points = new ArrayList<Vector>();
        for (var room = ends.end(); reachedBy.get(room) != null; ) {
            var passage = reachedBy.get(room);
            var landing = landing(map, passage.door(), room);
            if (landing.isEmpty()) {
                return Optional.empty();
            }
            points.addFirst(landing.get());
            room = other(passage, room);
        }
        return Optional.of(List.copyOf(points));
    }

    private static String other(Passage passage, String room) {
        return passage.rooms().get(0).equals(room) ? passage.rooms().get(1) : passage.rooms().get(0);
    }

    /** The two rooms a door joins; a door that names one finds the other just past its doorway. */
    private Optional<Passage> passage(ArenaMap map, ArenaMap.Door door) {
        return passages.computeIfAbsent(door, ignored -> {
            if (door.rooms().size() == 2) {
                return Optional.of(new Passage(door, door.rooms()));
            }
            var named = door.rooms().getFirst();
            return around(map, door).map(place -> map.roomAt(place.clone().add(0, BODY_HEIGHT, 0)))
                    .flatMap(Optional::stream).map(ArenaMap.Room::id).filter(room -> !room.equals(named)).findFirst()
                    .map(room -> new Passage(door, List.of(named, room)));
        });
    }

    /** The nearest open place in {@code room} just past {@code door}, searched a few blocks out and down, as stairs go. */
    private Optional<Vector> landing(ArenaMap map, ArenaMap.Door door, String room) {
        return landings.computeIfAbsent(new Side(door, room), ignored -> around(map, door)
                .filter(place -> map.roomAt(place.clone().add(0, BODY_HEIGHT, 0)).map(found -> found.id().equals(room)).orElse(false)
                        && place.getBlock().isPassable() && place.clone().add(0, 1, 0).getBlock().isPassable())
                .findFirst().map(Location::toVector));
    }

    /** The places around a doorway outside its box, nearest first. */
    private static Stream<Location> around(ArenaMap map, ArenaMap.Door door) {
        var box = door.box();
        double x = (box.minX() + box.maxX() + 1) / 2.0;
        double z = (box.minZ() + box.maxZ() + 1) / 2.0;
        var places = new ArrayList<Location>();
        for (int reach = 1; reach <= LANDING_REACH; reach++) {
            for (int drop = 0; drop <= LANDING_DROP; drop++) {
                for (var side : SIDES) {
                    var place = new Location(map.world(), x + side[0] * (reach + (box.maxX() - box.minX()) / 2.0),
                            box.minY() - drop, z + side[1] * (reach + (box.maxZ() - box.minZ()) / 2.0));
                    if (!box.contains(place)) {
                        places.add(place);
                    }
                }
            }
        }
        return places.stream();
    }
}
