package me.blockcraft.zombies.config;

import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.zombies.game.Blow;
import me.blockcraft.zombies.game.Difficulty;
import me.blockcraft.zombies.game.EnemyKind;
import me.blockcraft.zombies.game.boss.Aggro;
import me.blockcraft.zombies.game.boss.BossSpec;
import me.blockcraft.zombies.game.boss.FollowUp;
import me.blockcraft.zombies.game.boss.Footwork;
import me.blockcraft.zombies.game.boss.Move;
import me.blockcraft.zombies.game.boss.Span;
import me.blockcraft.zombies.game.boss.Stance;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Reads {@code bosses}: each boss kind's moveset, phases, stance, footwork and weak point. A broken reference, such as a
 * follow-up to a move the boss lacks or a phase without a move to pick, stops the start.
 */
final class BossSpecs {

    /** How far a move without a max-range reaches: any distance a fighter in sight could stand at. */
    private static final double FAR = 128;
    /** How much faster than its own pace a wind-up's clip may play to meet a short wind-up. */
    private static final int CLIP_SPEED = 3;
    /** The shortest wind-up whose zone shows: it is drawn every other tick. */
    private static final int SHORTEST_WINDUP = 3;
    /** A shockwave may sweep a whole arena floor, far past any other zone. */
    private static final double WAVE_REACH = 32;

    private BossSpecs() {
    }

    static Map<EnemyKind, BossSpec> from(StrictConfig yaml) {
        var section = yaml.section("bosses");
        var specs = new EnumMap<EnemyKind, BossSpec>(EnemyKind.class);
        for (var key : section.keys()) {
            specs.put(kind(section, key), boss(section.section(key)));
        }
        return Map.copyOf(specs);
    }

    private static BossSpec boss(StrictConfig yaml) {
        var phasesSection = yaml.section("phases");
        var phases = phases(phasesSection);
        var difficulties = yaml.has("difficulty") ? difficulties(yaml.section("difficulty")) : Map.<Difficulty, BossSpec.Pressure>of();
        double fastest = phases.stream().mapToDouble(BossSpec.Phase::windup).min().orElse(1)
                * Math.min(1, difficulties.values().stream().mapToDouble(BossSpec.Pressure::windup).min().orElse(1));
        var movesSection = yaml.section("moves");
        var moves = new LinkedHashMap<String, Move>();
        for (var id : movesSection.keys()) {
            var move = move(id, movesSection.section(id), fastest);
            if (move.pick().phases().stream().anyMatch(phase -> phase < 1 || phase > phases.size())) {
                throw invalid(movesSection.section(id), "phases", "phases between 1 and " + phases.size());
            }
            if (move.hazard().filter(hazard -> hazard.fromPhase() > phases.size()).isPresent()) {
                throw invalid(movesSection.section(id).section("hazard"), "phase", "a phase up to " + phases.size());
            }
            moves.put(id, move);
        }
        for (var move : moves.values()) {
            var section = movesSection.section(move.id());
            refer(section, "follow-ups", move.followUps(), moves);
            if (move.feint().filter(feint -> !moves.containsKey(feint.into()) || feint.into().equals(move.id())).isPresent()) {
                throw invalid(section.section("feint"), "into", "another of the boss's moves");
            }
        }
        for (int index = 0; index < phases.size(); index++) {
            int phase = index + 1;
            var section = phasesSection.section(String.valueOf(phase));
            var current = phases.get(index);
            if (current.roar().filter(roar -> !moves.containsKey(roar)).isPresent()) {
                throw invalid(section, "roar", "one of the boss's moves");
            }
            for (var entry : current.followUps().entrySet()) {
                if (!moves.containsKey(entry.getKey())) {
                    throw invalid(section.section("follow-ups"), entry.getKey(), "one of the boss's moves");
                }
                refer(section.section("follow-ups"), entry.getKey(), entry.getValue(), moves);
            }
            if (moves.values().stream().noneMatch(move -> move.pick().weight() > 0 && move.pick().phases().contains(phase))) {
                throw invalid(yaml, "moves", "at least one move with weight in phase " + phase);
            }
            for (var move : moves.values()) {
                if (loops(move.id(), current, moves)) {
                    throw invalid(movesSection.section(move.id()), "follow-ups", "a string that ends, not one that comes back to "
                            + move.id() + " in phase " + phase);
                }
            }
        }
        var footwork = footwork(yaml.section("footwork"));
        if (footwork.gapClosers().stream().anyMatch(id -> !moves.containsKey(id))) {
            throw invalid(yaml.section("footwork"), "gap-closers", "moves of the boss");
        }
        var cheese = yaml.has("cheese") ? Optional.of(cheese(yaml.section("cheese"))) : Optional.<BossSpec.Cheese>empty();
        if (cheese.filter(each -> !moves.containsKey(each.debris()) || !moves.containsKey(each.flare())).isPresent()) {
            throw invalid(yaml.section("cheese"), "", "naming a debris and a flare move of the boss");
        }
        var weak = yaml.section("weak-point");
        return new BossSpec(teamHealth(yaml), difficulties, yaml.has("max-hit") ? Math.clamp(yaml.decimal("max-hit"), 0.05, 1) : 1,
                Math.max(1, yaml.integer("reach-ticks")),
                new BossSpec.WeakPoint(Math.clamp(weak.decimal("angle"), 0, 180), Math.max(1, weak.decimal("exposed")),
                        Math.max(1, weak.decimal("stunned")), Math.max(1, weak.decimal("broken"))),
                stance(yaml.section("stance")), text(yaml, "stun-clip"), footwork, aggro(yaml.section("aggro")),
                reads(yaml.section("reads")), cheese, style(yaml.section("style")), phases, moves);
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
            var followUps = new LinkedHashMap<String, List<FollowUp>>();
            if (section.has("follow-ups")) {
                var overrides = section.section("follow-ups");
                overrides.keys().forEach(move -> followUps.put(move, followUps(overrides.section(move))));
            }
            phases.add(new BossSpec.Phase(health, bar, Math.clamp(section.decimal("windup"), 0.3, 2), Math.clamp(section.decimal("combo"), 0, 1),
                    section.has("delay") ? Optional.of(span(section, "delay")) : Optional.empty(), text(section, "roar"), followUps,
                    section.has("crack") ? Math.clamp(section.decimal("crack"), 0, 24) : 0));
        }
        if (phases.isEmpty() || phases.size() != yaml.keys().size()) {
            throw invalid(yaml, "", "phases numbered from 1 without gaps");
        }
        return phases;
    }

    /** {@code fastest} is the smallest phase wind-up factor, which every wind-up and what hangs on it must still bear. */
    private static Move move(String id, StrictConfig yaml, double fastest) {
        var shape = shape(yaml);
        boolean lasts = shape instanceof Move.Shape.Charge || shape instanceof Move.Shape.Leap || shape instanceof Move.Shape.Shockwave
                || shape instanceof Move.Shape.Toss || shape instanceof Move.Shape.Debris;
        var windup = span(yaml, "windup-ticks");
        int shortest = windup.times(fastest).min();
        if (shortest < SHORTEST_WINDUP) {
            throw invalid(yaml, "windup-ticks", "at least " + SHORTEST_WINDUP + " in its fastest phase, so its zone shows");
        }
        int recover = Math.max(0, yaml.integer("recover-ticks"));
        var phases = new HashSet<>(yaml.integers("phases"));
        double minRange = yaml.has("min-range") ? Math.max(0, yaml.decimal("min-range")) : 0;
        var clip = text(yaml, "clip");
        if (clip.isPresent() != yaml.has("clip-lead-ticks")) {
            throw invalid(yaml, "clip-lead-ticks", "set beside a clip, and only there, or the clip never plays");
        }
        int lead = clip.isPresent() ? yaml.integer("clip-lead-ticks") : 0;
        if (clip.isPresent() && (lead < 1 || lead > CLIP_SPEED * shortest)) {
            throw invalid(yaml, "clip-lead-ticks", "from 1 to " + CLIP_SPEED + " times the shortest windup-ticks in its fastest phase");
        }
        var feint = yaml.has("feint") ? Optional.of(feint(yaml.section("feint"), shortest)) : Optional.<Move.Feint>empty();
        return new Move(id, shape,
                new Move.Clips(clip, lead, text(yaml, "hold-clip"), yaml.has("hold-lerp-ticks") ? Math.max(0, yaml.integer("hold-lerp-ticks")) : 0,
                        text(yaml, "active-clip")),
                new Move.Timing(windup, Math.max(lasts ? 1 : 0, yaml.integer("active-ticks")), recover,
                        yaml.has("exposed-ticks") ? Math.clamp(yaml.integer("exposed-ticks"), 0, recover) : 0),
                new Move.Aim(Math.clamp(yaml.decimal("turn"), 0, 180), Math.max(0, yaml.integer("lock-ticks")),
                        yaml.has("active-turn") ? Math.clamp(yaml.decimal("active-turn"), 0, 180) : 0,
                        yaml.has("lead-ticks") ? Math.max(0, yaml.integer("lead-ticks")) : 0),
                new Move.Pick(Math.max(0, yaml.decimal("weight")), phases, minRange,
                        yaml.has("max-range") ? Math.max(minRange, yaml.decimal("max-range")) : FAR,
                        yaml.has("cooldown-ticks") ? Math.max(0, yaml.integer("cooldown-ticks")) : 0,
                        yaml.has("after-dodge-ticks") ? Math.max(0, yaml.integer("after-dodge-ticks")) : 0),
                Math.max(0, yaml.decimal("damage")), yaml.has("knockback") ? Math.clamp(yaml.decimal("knockback"), 0, 3) : 0,
                yaml.has("sound") ? Optional.of(sound(yaml, "sound")) : Optional.empty(), yaml.has("invulnerable") && yaml.flag("invulnerable"),
                yaml.has("hazard") ? Optional.of(hazard(yaml.section("hazard"))) : Optional.empty(),
                yaml.has("follow-ups") ? followUps(yaml.section("follow-ups")) : List.of(), feint);
    }

    private static Move.Shape shape(StrictConfig yaml) {
        return switch (yaml.text("kind")) {
            case "slam" -> new Move.Shape.Slam(radius(yaml, "radius"), yaml.has("offset") ? Math.clamp(yaml.decimal("offset"), 0, 8) : 0);
            case "sweep" -> new Move.Shape.Sweep(angle(yaml), radius(yaml, "range"),
                    yaml.has("clearance") ? Math.clamp(yaml.decimal("clearance"), 0, 2) : 0);
            case "charge" -> new Move.Shape.Charge(Math.clamp(yaml.decimal("speed"), 0.2, 1.5), Math.clamp(yaml.decimal("width"), 0.3, 3),
                    Math.max(0, yaml.integer("stun-ticks")));
            case "leap" -> new Move.Shape.Leap(radius(yaml, "radius"), Math.clamp(yaml.decimal("height"), 0.5, 8));
            case "shockwave" -> new Move.Shape.Shockwave(Math.clamp(yaml.decimal("radius"), 0.5, WAVE_REACH),
                    yaml.has("roar") ? Optional.of(sound(yaml, "roar")) : Optional.empty());
            case "grab" -> new Move.Shape.Grab(angle(yaml), Math.clamp(yaml.decimal("range"), 1, 6),
                    yaml.has("lunge") ? Math.clamp(yaml.decimal("lunge"), 0, 8) : 0, Math.max(1, yaml.integer("hold-ticks")),
                    Math.max(1, yaml.integer("solo-hold-ticks")), Math.clamp(yaml.decimal("free-share"), 0.005, 1),
                    yaml.has("hold-damage") ? Math.max(0, yaml.decimal("hold-damage")) : 0);
            case "toss" -> new Move.Shape.Toss(Math.clamp(yaml.decimal("distance"), 1, 16));
            case "projectile" -> new Move.Shape.Projectile(Math.clamp(yaml.decimal("speed"), 0.1, 2), radius(yaml, "radius"),
                    item(yaml), (float) (yaml.has("scale") ? Math.clamp(yaml.decimal("scale"), 0.2, 4) : 1),
                    yaml.has("arc") ? Math.clamp(yaml.decimal("arc"), 0, 12) : 0);
            case "roar" -> new Move.Shape.Roar(radius(yaml, "radius"), yaml.has("adds") ? adds(yaml.section("adds")) : Map.of(),
                    yaml.has("heal") ? Math.clamp(yaml.decimal("heal"), 0, 1) : 0);
            case "flare" -> new Move.Shape.Flare(radius(yaml, "radius"), Math.clamp(yaml.decimal("safe"), 0, 16));
            case "debris" -> new Move.Shape.Debris(radius(yaml, "radius"), Math.max(0, yaml.decimal("beyond")),
                    yaml.has("pieces") ? Math.clamp(yaml.integer("pieces"), 1, 6) : 1, yaml.has("spread") ? Math.clamp(yaml.decimal("spread"), 0, 4) : 0);
            default -> throw invalid(yaml, "kind", "slam, sweep, charge, leap, shockwave, grab, toss, projectile, roar, flare or debris");
        };
    }

    /**
     * A move's follow-ups, in order, each keyed by the move it plays: {@code when} it may (always, near, far, behind,
     * dodged or holding; near and far within {@code distance}, behind beyond {@code angle}), its {@code delay} and its
     * {@code chance}.
     */
    private static List<FollowUp> followUps(StrictConfig yaml) {
        var followUps = new ArrayList<FollowUp>();
        for (var move : yaml.keys()) {
            var section = yaml.section(move);
            var when = switch (section.has("when") ? section.text("when") : "always") {
                case "always" -> new FollowUp.When.Always();
                case "near" -> new FollowUp.When.Near(Math.max(0, section.decimal("distance")));
                case "far" -> new FollowUp.When.Far(Math.max(0, section.decimal("distance")));
                case "behind" -> new FollowUp.When.Behind(Math.clamp(section.decimal("angle"), 0, 180));
                case "dodged" -> new FollowUp.When.Dodged();
                case "holding" -> new FollowUp.When.Holding();
                default -> throw invalid(section, "when", "always, near, far, behind, dodged or holding");
            };
            followUps.add(new FollowUp(move, when, section.has("delay") ? span(section, "delay") : Span.ZERO,
                    section.has("chance") ? Math.clamp(section.decimal("chance"), 0, 1) : 1));
        }
        return followUps;
    }

    private static void refer(StrictConfig yaml, String key, List<FollowUp> followUps, Map<String, Move> moves) {
        followUps.stream().filter(followUp -> !moves.containsKey(followUp.move())).findFirst().ifPresent(followUp -> {
            throw invalid(yaml.section(key), followUp.move(), "named after one of the boss's moves");
        });
    }

    /** {@code shortest} is the shortest wind-up of the move it turns, in its fastest phase. */
    private static Move.Feint feint(StrictConfig yaml, int shortest) {
        int at = yaml.integer("at-ticks");
        if (at < 1 || at >= shortest) {
            throw invalid(yaml, "at-ticks", "between 1 and the shortest windup-ticks in the fastest phase");
        }
        return new Move.Feint(yaml.text("into"), at);
    }

    /** Whether the follow-ups and feints {@code start} leads to in {@code phase} can come back to it: a string without an end. */
    private static boolean loops(String start, BossSpec.Phase phase, Map<String, Move> moves) {
        var seen = new HashSet<String>();
        var open = new ArrayDeque<>(next(moves.get(start), phase));
        while (!open.isEmpty()) {
            var id = open.pop();
            if (id.equals(start)) {
                return true;
            }
            if (seen.add(id)) {
                open.addAll(next(moves.get(id), phase));
            }
        }
        return false;
    }

    private static List<String> next(Move move, BossSpec.Phase phase) {
        return Stream.concat(phase.followUps().getOrDefault(move.id(), move.followUps()).stream().map(FollowUp::move),
                move.feint().map(Move.Feint::into).stream()).toList();
    }

    private static Stance.Rules stance(StrictConfig yaml) {
        var blows = new EnumMap<Blow.Kind, Double>(Blow.Kind.class);
        var section = yaml.section("blows");
        for (var kind : Blow.Kind.values()) {
            blows.put(kind, Math.max(0, section.decimal(kind.name().toLowerCase(Locale.ROOT))));
        }
        return new Stance.Rules(Math.max(1, yaml.decimal("points")), Math.max(0, yaml.decimal("per-fighter")), Math.max(0, yaml.decimal("regen")),
                Math.max(0, yaml.integer("regen-delay-ticks")), Math.clamp(yaml.decimal("hyperarmour"), 0, 1),
                Math.clamp(yaml.decimal("hyperarmour-factor"), 0, 1), Math.max(1, yaml.integer("break-ticks")),
                Math.clamp(yaml.decimal("refill"), 0.05, 1), Math.max(0, yaml.integer("immune-ticks")), Math.clamp(yaml.decimal("riposte"), 0, 1),
                text(yaml, "clip"), blows, Math.max(0, section.decimal("core")));
    }

    private static Footwork.Rules footwork(StrictConfig yaml) {
        return new Footwork.Rules(span(yaml, "strafe-ticks"), Math.clamp(yaml.decimal("strafe-speed"), 0, 0.5),
                Math.max(0, yaml.integer("backstep-after")), Math.max(1, yaml.integer("backstep-ticks")),
                Math.clamp(yaml.decimal("backstep-speed"), 0, 1.5), Math.clamp(yaml.decimal("walk-speed"), 0.2, 3),
                Math.max(1, yaml.decimal("far")), Math.max(1, yaml.integer("far-ticks")), yaml.texts("gap-closers"),
                text(yaml, "strafe-left"), text(yaml, "strafe-right"), text(yaml, "backstep"));
    }

    private static Aggro.Rules aggro(StrictConfig yaml) {
        return new Aggro.Rules(Math.max(0, yaml.decimal("damage")), Math.max(0, yaml.decimal("proximity")), Math.max(0, yaml.decimal("chance")),
                Math.max(1, yaml.integer("window-ticks")), Math.max(1, yaml.decimal("range")));
    }

    private static BossSpec.Reads reads(StrictConfig yaml) {
        return new BossSpec.Reads(Math.max(0.5, yaml.decimal("dodge")), Math.max(1, yaml.integer("reload-ticks")),
                Math.max(0, yaml.decimal("reload-range")), Math.max(0, yaml.integer("reload-cooldown-ticks")),
                Math.max(1, yaml.integer("fast-ticks")));
    }

    private static BossSpec.Cheese cheese(StrictConfig yaml) {
        int debris = Math.max(1, yaml.integer("debris-ticks"));
        return new BossSpec.Cheese(debris, Math.max(debris, yaml.integer("flare-ticks")), yaml.text("debris"), yaml.text("flare"));
    }

    /** Keyed by difficulty, each key optional and 1 when left out; a difficulty without an entry presses as normal does. */
    private static Map<Difficulty, BossSpec.Pressure> difficulties(StrictConfig yaml) {
        var difficulties = new EnumMap<Difficulty, BossSpec.Pressure>(Difficulty.class);
        for (var key : yaml.keys()) {
            var difficulty = Arrays.stream(Difficulty.values()).filter(each -> each.key().equals(key)).findFirst()
                    .orElseThrow(() -> invalid(yaml, key, "a difficulty: normal, hard or nightmare"));
            var section = yaml.section(key);
            difficulties.put(difficulty, new BossSpec.Pressure(factor(section, "health"), factor(section, "damage"), factor(section, "windup"),
                    factor(section, "pause")));
        }
        return difficulties;
    }

    private static double factor(StrictConfig yaml, String key) {
        return yaml.has(key) ? Math.clamp(yaml.decimal(key), 0.3, 3) : 1;
    }

    /** Multipliers of its health for one, two, ... fighters, each a positive number; none scales it by the wave. */
    private static List<Double> teamHealth(StrictConfig yaml) {
        if (!yaml.has("team-health")) {
            return List.of();
        }
        var texts = yaml.texts("team-health");
        var factors = texts.stream().filter(text -> text.matches("\\d+(\\.\\d+)?")).map(Double::parseDouble).filter(factor -> factor > 0).toList();
        if (factors.isEmpty() || factors.size() != texts.size()) {
            throw invalid(yaml, "team-health", "a list of positive numbers, one per team size");
        }
        return factors;
    }

    private static Move.Hazard hazard(StrictConfig yaml) {
        return new Move.Hazard(Math.max(1, yaml.integer("phase")), Math.max(1, yaml.integer("ticks")), radius(yaml, "radius"),
                Math.max(0, yaml.decimal("damage")));
    }

    private static Map<EnemyKind, Integer> adds(StrictConfig yaml) {
        var adds = new EnumMap<EnemyKind, Integer>(EnemyKind.class);
        for (var key : yaml.keys()) {
            adds.put(kind(yaml, key), Math.clamp(yaml.integer(key), 1, 8));
        }
        return adds;
    }

    private static EnemyKind kind(StrictConfig yaml, String key) {
        return Arrays.stream(EnemyKind.values()).filter(each -> each.key().equals(key)).findFirst()
                .orElseThrow(() -> invalid(yaml, key, "an enemy kind"));
    }

    private static BossSpec.Style style(StrictConfig yaml) {
        var particle = Arrays.stream(Particle.values()).filter(each -> each.name().equalsIgnoreCase(yaml.text("particle")))
                .filter(each -> each.getDataType() == Void.class).findFirst()
                .orElseThrow(() -> invalid(yaml, "particle", "a particle that needs no data, such as flame"));
        return new BossSpec.Style(color(yaml, "outline"), color(yaml, "fill"), particle, sound(yaml, "windup-sound"), sound(yaml, "strike-sound"));
    }

    private static Span span(StrictConfig yaml, String key) {
        return Span.parse(yaml.text(key)).orElseThrow(() -> invalid(yaml, key, "ticks such as 20, or a range such as 20to40"));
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
