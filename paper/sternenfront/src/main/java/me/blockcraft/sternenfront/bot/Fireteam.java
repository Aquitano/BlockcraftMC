package me.blockcraft.sternenfront.bot;

import me.blockcraft.sternenfront.game.Faction;

import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/** What one fireteam goes for together: its members by number, leader first, and the post and route they share. */
final class Fireteam {

    final int id;
    final Faction faction;
    final List<Integer> members;
    int objective = -1;
    int route;
    int leader = -1;
    boolean assaulting;
    /** Whether its objective is a post its faction already holds, which it defends rather than storms. */
    boolean holding;
    boolean regrouping;
    long waitingSince = -1;
    /** Where the team last knew an enemy to be while any member still remembers one. */
    Location threat;
    long contactSince = -1;
    /** Where a member's killer stood, which the team treats as contact until {@code alarmUntil}. */
    Location alarm;
    long alarmUntil;
    int flanker = -1;
    /** The enemy a member last engaged, whom smart members pick before a nearer one. */
    UUID focus;
    /** The posts this team's guards hold against more seen enemies than friends, as of its last command. */
    Set<Integer> outnumberedAt = Set.of();
    /** The player whose order the team took when it last chose its objective, if it took one. */
    UUID following;
    final FallBack fallBack = new FallBack();
    boolean fallingBack;
    /** Whether enemies outnumber the team two to one round its leader; a team falling back without that fights on the way. */
    boolean outnumbered;
    final Bounding bounding = new Bounding();
    /** The members near the leader that bound under fire, leader first, as of its last command. */
    List<Integer> bounders = List.of();
    /** Where the leader walked, newest first, a step apart. */
    final Deque<Location> trail = new ArrayDeque<>();
    private int avoided = -1;
    private long avoidedUntil;

    Fireteam(int id, Faction faction, List<Integer> members) {
        this.id = id;
        this.faction = faction;
        this.members = members;
    }

    enum Place { IN_COLUMN, AHEAD, STRAGGLING, AWAY }

    /**
     * Where a member stands against its leader on the way to {@code objective}: a member that has further to go is
     * behind, however the route bends, and only one in the gap between {@code near} and {@code away} holds the team up.
     */
    static Place place(Vector leader, Vector member, Vector objective, double spacing, double near, double away) {
        double gap = leader.distance(member);
        double lag = left(member, objective) - left(leader, objective);
        if (gap >= away) {
            return Place.AWAY;
        }
        if (lag < -spacing) {
            return Place.AHEAD;
        }
        return lag > 0 && gap > near ? Place.STRAGGLING : Place.IN_COLUMN;
    }

    /**
     * How fast a member walks to its place {@code gap} blocks away: the leader's pace once there, so it neither
     * overruns the place nor stops and starts, and up to a run when it has fallen a few places behind.
     */
    static double followPace(double gap, double spacing, double walk, double sprint) {
        return Math.clamp(walk + (sprint - walk) * (gap - spacing) / (2 * spacing), walk, sprint);
    }

    /** The lookout for the member of {@code rank}, those nearest the enemy first, so the team faces the attackers. */
    static int lookout(List<Vector> lookouts, Vector enemy, int rank) {
        var facing = IntStream.range(0, lookouts.size()).boxed()
                .sorted(Comparator.comparingDouble(index -> left(lookouts.get(index), enemy))).toList();
        return facing.get(rank % facing.size());
    }

    static double left(Vector at, Vector objective) {
        return Math.hypot(at.getX() - objective.getX(), at.getZ() - objective.getZ());
    }

    /**
     * Which of the two elements a member of {@code bounders} runs with. They alternate over the members bounding now,
     * so a guard or flanker gone from the line never leaves both elements on one side.
     */
    int element(int number) {
        return bounders.indexOf(number) % 2;
    }

    /** Whether a member bounds with the element running now; anyone outside {@code bounders} never does. */
    boolean moves(int number) {
        int index = bounders.indexOf(number);
        return index >= 0 && index % 2 == bounding.moving();
    }

    void avoid(int post, long until) {
        avoided = post;
        avoidedUntil = until;
    }

    boolean avoiding(int post, long tick) {
        return post == avoided && tick < avoidedUntil;
    }

    /** The point {@code distance} blocks back along where the leader walked, so a column keeps to walkable ground. */
    static Location behind(Location leader, Iterable<Location> trail, double distance) {
        var reached = leader;
        double walked = 0;
        for (var step : trail) {
            walked += step.distance(reached);
            reached = step;
            if (walked >= distance) {
                break;
            }
        }
        return reached.clone();
    }
}
