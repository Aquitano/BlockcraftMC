package me.blockcraft.sternenfront.game;

import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.api.scene.Scenes;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The fight a player is not in, heard from afar: the shots and blasts of each stretch of {@link Settings#cadenceTicks}
 * gather into fights, and every player on the field hears the busiest one they are not part of, quieter and lower the
 * farther it is, from the side it lies on.
 */
public final class DistantBattle {

    private static final int MIN_FIGHTERS = 4;
    private static final int BOTH_SIDES = 2;

    /**
     * {@code presentation.distant-battle}: a fight needs {@code minActivity}, a blast counting {@code blastWeight} shots,
     * and is heard between {@code near} and {@code far} blocks away, {@code offset} blocks from the listener towards it.
     */
    record Settings(boolean enabled, int cadenceTicks, int cellSize, int minActivity, int blastWeight, double offset,
                    double near, double far, float nearVolume, float farVolume, float nearPitch, float farPitch) {

        static Settings from(ConfigurationSection config) {
            var section = BundledDefaults.strict(config).section("presentation").section("distant-battle");
            var range = section.section("range");
            var volume = section.section("volume");
            var pitch = section.section("pitch");
            double near = Math.max(1, range.decimal("min"));
            return new Settings(section.flag("enabled"), Math.clamp(section.integer("cadence-ticks"), 10, 200),
                    Math.clamp(section.integer("cell-size"), 4, 64), Math.max(1, section.integer("min-activity")),
                    Math.max(1, section.integer("blast-weight")), Math.clamp(section.decimal("offset"), 0, 16),
                    near, Math.max(near + 1, range.decimal("max")),
                    (float) Math.clamp(volume.decimal("near"), 0, 1), (float) Math.clamp(volume.decimal("far"), 0, 1),
                    (float) Math.clamp(pitch.decimal("near"), 0.5, 2), (float) Math.clamp(pitch.decimal("far"), 0.5, 2));
        }

        float volume(double distance) {
            return (float) lerp(nearVolume, farVolume, distance);
        }

        float pitch(double distance) {
            return (float) lerp(nearPitch, farPitch, distance);
        }

        private double lerp(double atNear, double atFar, double distance) {
            double share = Math.clamp((distance - near) / (far - near), 0, 1);
            return atNear + (atFar - atNear) * share;
        }
    }

    /** A square of the map {@code size} blocks across. */
    record Cell(int x, int z) {
        static Cell of(double x, double z, int size) {
            return new Cell(Math.floorDiv((int) Math.floor(x), size), Math.floorDiv((int) Math.floor(z), size));
        }

        double middleX(int size) {
            return (x + 0.5) * size;
        }

        double middleZ(int size) {
            return (z + 0.5) * size;
        }

        boolean touches(Cell other) {
            return Math.abs(x - other.x) <= 1 && Math.abs(z - other.z) <= 1;
        }
    }

    /** A shot or a blast where it was heard, with the sound it makes from afar. A blast names no side. */
    record Heard(double x, double z, SoundCue cue, Optional<Faction> side) {
        boolean blast() {
            return side.isEmpty();
        }
    }

    /**
     * Touching cells that heard anything, with how much they heard and from how many sides, at the middle of its
     * cells, and the sound it gives: its last blast's, or without one its last shot's. The middle is of the cells, not of
     * the shots, so that a fight never gives away where one fighter stands.
     */
    record Fight(Set<Cell> cells, double x, double z, int shots, int blasts, int sides, SoundCue cue) {
        int activity(int blastWeight) {
            return shots + blasts * blastWeight;
        }

        double distance(double fromX, double fromZ) {
            return Math.hypot(x - fromX, z - fromZ);
        }
    }

    static List<Fight> fights(List<Heard> heard, int cellSize) {
        Function<Heard, Cell> cellOf = each -> Cell.of(each.x(), each.z(), cellSize);
        var fights = new ArrayList<Fight>();
        var unvisited = heard.stream().map(cellOf).collect(Collectors.toCollection(HashSet::new));
        while (!unvisited.isEmpty()) {
            var first = unvisited.iterator().next();
            unvisited.remove(first);
            var cells = new HashSet<Cell>();
            var queue = new ArrayDeque<Cell>(List.of(first));
            while (!queue.isEmpty()) {
                var cell = queue.poll();
                cells.add(cell);
                for (var next : List.copyOf(unvisited)) {
                    if (cell.touches(next)) {
                        unvisited.remove(next);
                        queue.add(next);
                    }
                }
            }
            var inFight = heard.stream().filter(each -> cells.contains(cellOf.apply(each))).toList();
            int blasts = (int) inFight.stream().filter(Heard::blast).count();
            boolean sounded = blasts > 0;
            var cue = inFight.stream().filter(each -> each.blast() == sounded)
                    .reduce((earlier, later) -> later).orElseThrow().cue();
            int sides = (int) inFight.stream().flatMap(each -> each.side().stream()).distinct().count();
            double x = cells.stream().mapToDouble(cell -> cell.middleX(cellSize)).average().orElseThrow();
            double z = cells.stream().mapToDouble(cell -> cell.middleZ(cellSize)).average().orElseThrow();
            fights.add(new Fight(Set.copyOf(cells), x, z, inFight.size() - blasts, blasts, sides, cue));
        }
        return fights;
    }

    /**
     * The busiest fight that the listener at {@code x}, {@code z} is out of and can hear, the nearer of two as busy. One
     * side firing alone is no fight, so shots at nothing tell the enemy nothing. A listener in a cell of the fight or
     * next to one is in it, however far its middle.
     */
    static Optional<Fight> pick(List<Fight> fights, double x, double z, Settings settings) {
        var here = Cell.of(x, z, settings.cellSize());
        return fights.stream()
                .filter(fight -> fight.activity(settings.blastWeight()) >= settings.minActivity())
                .filter(fight -> fight.sides() >= BOTH_SIDES)
                .filter(fight -> fight.cells().stream().noneMatch(here::touches))
                .filter(fight -> fight.distance(x, z) >= settings.near() && fight.distance(x, z) <= settings.far())
                .max(Comparator.<Fight>comparingInt(fight -> fight.activity(settings.blastWeight()))
                        .thenComparing(Comparator.<Fight>comparingDouble(fight -> fight.distance(x, z)).reversed()));
    }

    private final SternenfrontGame game;
    private final Settings settings;
    private final List<Heard> heard = new ArrayList<>();
    private boolean listening;

    DistantBattle(SternenfrontGame game, Settings settings) {
        this.game = game;
        this.settings = settings;
    }

    void shot(Faction side, Location from, SoundCue cue) {
        if (listening) heard.add(new Heard(from.getX(), from.getZ(), cue, Optional.of(side)));
    }

    public void blast(Location at) {
        if (listening) heard.add(new Heard(at.getX(), at.getZ(), SoundCue.GRENADE_EXPLODE, Optional.empty()));
    }

    void tick(long tick) {
        if (!settings.enabled() || tick % settings.cadenceTicks() != 0) return;
        var window = List.copyOf(heard);
        heard.clear();
        listening = game.combatants().size() >= MIN_FIGHTERS;
        if (!listening || window.isEmpty()) return;
        var fights = fights(window, settings.cellSize());
        for (var fighter : game.combatants()) {
            if (!(fighter instanceof Player player) || Scenes.isViewing(player)) continue;
            var at = player.getLocation();
            pick(fights, at.getX(), at.getZ(), settings).ifPresent(fight -> {
                double distance = fight.distance(at.getX(), at.getZ());
                var towards = new Vector(fight.x() - at.getX(), 0, fight.z() - at.getZ()).normalize().multiply(settings.offset());
                var from = player.getEyeLocation().add(towards);
                fight.cue().playTo(player, from, settings.volume(distance), settings.pitch(distance));
            });
        }
    }

    void clear() {
        heard.clear();
        listening = false;
    }
}
