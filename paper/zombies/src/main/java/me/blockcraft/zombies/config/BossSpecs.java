package me.blockcraft.zombies.config;

import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.zombies.game.boss.Move;
import me.blockcraft.zombies.game.boss.Posture;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reads {@code bosses}: each boss kind's moveset, phases, weak point and posture. A broken reference, such as a move in
 * a phase the boss does not have or a phase without a move to pick, stops the start.
 */
final class BossSpecs {

    /** How far a move without a max-range reaches: any distance a fighter in sight could stand at. */
    private static final double FAR = 128;

    private BossSpecs() {
    }

    static Map<EnemyKind, BossSpec> from(StrictConfig yaml) {
        var section = yaml.section("bosses");
        var specs = new EnumMap<EnemyKind, BossSpec>(EnemyKind.class);
        for (var key : section.keys()) {
            var kind = Arrays.stream(EnemyKind.values()).filter(each -> each.key().equals(key)).findFirst()
                    .orElseThrow(() -> invalid(section, key, "an enemy kind"));
            specs.put(kind, boss(section.section(key)));
        }
        return Map.copyOf(specs);
    }

    private static BossSpec boss(StrictConfig yaml) {
        var phases = phases(yaml.section("phases"));
        var movesSection = yaml.section("moves");
        var moves = new LinkedHashMap<String, Move>();
        for (var id : movesSection.keys()) {
            var move = move(id, movesSection.section(id));
            if (move.phases().stream().anyMatch(phase -> phase < 1 || phase > phases.size())) {
                throw invalid(movesSection.section(id), "phases", "phases between 1 and " + phases.size());
            }
            if (move.hazard().filter(hazard -> hazard.fromPhase() > phases.size()).isPresent()) {
                throw invalid(movesSection.section(id).section("hazard"), "phase", "a phase up to " + phases.size());
            }
            moves.put(id, move);
        }
        for (int index = 0; index < phases.size(); index++) {
            int phase = index + 1;
            var roar = phases.get(index).roar();
            if (roar.isPresent() && !moves.containsKey(roar.get())) {
                throw invalid(yaml.section("phases").section(String.valueOf(phase)), "roar", "one of the boss's moves");
            }
            if (moves.values().stream().noneMatch(move -> move.weight() > 0 && move.phases().contains(phase))) {
                throw invalid(yaml, "moves", "at least one move with weight in phase " + phase);
            }
        }
        var posture = yaml.section("posture");
        return new BossSpec(Math.max(0, yaml.integer("gap-ticks")), Math.max(1, yaml.integer("reach-ticks")),
                Math.clamp(yaml.decimal("weak-angle"), 0, 180), Math.max(1, yaml.decimal("weak-multiplier")), text(yaml, "stagger-clip"),
                new Posture.Rules(Math.clamp(posture.decimal("share"), 0.01, 1), Math.max(1, posture.integer("window-ticks")),
                        Math.max(1, posture.integer("stagger-ticks"))),
                style(yaml.section("style")), phases, moves);
    }

    /** Keyed 1, 2, ... in order, each beginning at a lower share of health than the one before; the first at full health. */
    private static List<BossSpec.Phase> phases(StrictConfig yaml) {
        var phases = new ArrayList<BossSpec.Phase>();
        for (int phase = 1; yaml.has(String.valueOf(phase)); phase++) {
            var section = yaml.section(String.valueOf(phase));
            double health = Math.clamp(section.decimal("health"), 0, 1);
            if (phase == 1 ? health != 1 : health >= phases.getLast().health()) {
                throw invalid(section, "health", phase == 1 ? "1 in the first phase" : "below the phase before");
            }
            var bar = BossBar.Color.NAMES.value(section.text("bar").toLowerCase(Locale.ROOT));
            if (bar == null) {
                throw invalid(section, "bar", "a boss bar colour");
            }
            phases.add(new BossSpec.Phase(health, bar, Math.clamp(section.decimal("windup"), 0.3, 2),
                    Math.clamp(section.decimal("combo"), 0, 1), text(section, "roar")));
        }
        if (phases.isEmpty() || phases.size() != yaml.keys().size()) {
            throw invalid(yaml, "", "phases numbered from 1 without gaps");
        }
        return phases;
    }

    private static Move move(String id, StrictConfig yaml) {
        String kind = yaml.text("kind");
        var shape = switch (kind) {
            case "slam" -> new Move.Shape.Slam(radius(yaml, "radius"), yaml.has("offset") ? Math.clamp(yaml.decimal("offset"), 0, 8) : 0);
            case "sweep" -> new Move.Shape.Sweep(angle(yaml), radius(yaml, "range"));
            case "charge" -> new Move.Shape.Charge(Math.clamp(yaml.decimal("speed"), 0.2, 1.5), Math.clamp(yaml.decimal("width"), 0.3, 3),
                    Math.max(0, yaml.integer("stun-ticks")));
            case "leap" -> new Move.Shape.Leap(radius(yaml, "radius"), Math.clamp(yaml.decimal("height"), 0.5, 8));
            case "shockwave" -> new Move.Shape.Shockwave(radius(yaml, "radius"));
            case "grab" -> new Move.Shape.Grab(angle(yaml), Math.clamp(yaml.decimal("range"), 1, 6),
                    Math.max(1, yaml.integer("solo-hold-ticks")), Math.clamp(yaml.decimal("free-share"), 0.005, 1));
            case "projectile" -> new Move.Shape.Projectile(Math.clamp(yaml.decimal("speed"), 0.1, 2), radius(yaml, "radius"),
                    item(yaml), (float) (yaml.has("scale") ? Math.clamp(yaml.decimal("scale"), 0.2, 4) : 1));
            case "roar" -> new Move.Shape.Roar(radius(yaml, "radius"), yaml.has("adds") ? Optional.of(adds(yaml.section("adds"))) : Optional.empty());
            default -> throw invalid(yaml, "kind", "slam, sweep, charge, leap, shockwave, grab, projectile or roar");
        };
        boolean lasts = shape instanceof Move.Shape.Charge || shape instanceof Move.Shape.Leap
                || shape instanceof Move.Shape.Shockwave || shape instanceof Move.Shape.Grab;
        int recover = Math.max(0, yaml.integer("recover-ticks"));
        var phases = new HashSet<>(yaml.integers("phases"));
        double minRange = yaml.has("min-range") ? Math.max(0, yaml.decimal("min-range")) : 0;
        int windup = Math.max(1, yaml.integer("windup-ticks"));
        var clip = text(yaml, "clip");
        int lead = yaml.has("clip-lead-ticks") ? Math.max(0, yaml.integer("clip-lead-ticks")) : 0;
        if (lead > windup || lead > 0 && clip.isEmpty()) {
            throw invalid(yaml, "clip-lead-ticks", "at most windup-ticks, beside a clip");
        }
        return new Move(id, shape, new Move.Clips(clip, text(yaml, "strike-clip"), text(yaml, "end-clip"), lead),
                windup, Math.max(lasts ? 1 : 0, yaml.integer("active-ticks")), recover,
                yaml.has("exposed-ticks") ? Math.clamp(yaml.integer("exposed-ticks"), 0, recover) : 0,
                Math.max(0, yaml.decimal("damage")), yaml.has("knockback") ? Math.clamp(yaml.decimal("knockback"), 0, 3) : 0,
                Math.max(0, yaml.decimal("weight")), phases, minRange, yaml.has("max-range") ? Math.max(minRange, yaml.decimal("max-range")) : FAR,
                yaml.has("hazard") ? Optional.of(hazard(yaml.section("hazard"))) : Optional.empty());
    }

    private static Move.Hazard hazard(StrictConfig yaml) {
        return new Move.Hazard(Math.max(1, yaml.integer("phase")), Math.max(1, yaml.integer("ticks")), radius(yaml, "radius"),
                Math.max(0, yaml.decimal("damage")));
    }

    private static Move.Adds adds(StrictConfig yaml) {
        var key = yaml.text("kind");
        var kind = Arrays.stream(EnemyKind.values()).filter(each -> each.key().equals(key)).findFirst()
                .orElseThrow(() -> invalid(yaml, "kind", "an enemy kind"));
        return new Move.Adds(kind, Math.clamp(yaml.integer("count"), 1, 8));
    }

    private static BossSpec.Style style(StrictConfig yaml) {
        var particle = Arrays.stream(Particle.values()).filter(each -> each.name().equalsIgnoreCase(yaml.text("particle")))
                .filter(each -> each.getDataType() == Void.class).findFirst()
                .orElseThrow(() -> invalid(yaml, "particle", "a particle that needs no data, such as flame"));
        return new BossSpec.Style(color(yaml, "outline"), color(yaml, "fill"), particle, sound(yaml, "windup-sound"), sound(yaml, "strike-sound"));
    }

    private static Color color(StrictConfig yaml, String key) {
        var text = yaml.text(key);
        if (!text.matches("#[0-9a-fA-F]{6}")) {
            throw invalid(yaml, key, "a colour such as #FF6A1A");
        }
        return Color.fromRGB(Integer.parseInt(text.substring(1), 16));
    }

    private static String sound(StrictConfig yaml, String key) {
        var text = yaml.text(key);
        if (NamespacedKey.fromString(text) == null) {
            throw invalid(yaml, key, "a sound key such as minecraft:entity.blaze.ambient");
        }
        return text;
    }

    private static Material item(StrictConfig yaml) {
        var item = Material.matchMaterial(yaml.text("item"));
        if (item == null) {
            throw invalid(yaml, "item", "an item");
        }
        return item;
    }

    private static double radius(StrictConfig yaml, String key) {
        return Math.clamp(yaml.decimal(key), 0.5, 16);
    }

    private static double angle(StrictConfig yaml) {
        return Math.clamp(yaml.decimal("angle"), 5, 180);
    }

    private static Optional<String> text(StrictConfig yaml, String key) {
        return yaml.has(key) ? Optional.of(yaml.text(key)) : Optional.empty();
    }

    private static IllegalStateException invalid(StrictConfig yaml, String key, String expected) {
        var where = yaml.path().isEmpty() ? key : key.isEmpty() ? yaml.path() : yaml.path() + "." + key;
        return new IllegalStateException(yaml.file() + ": " + where + " must be " + expected);
    }
}
