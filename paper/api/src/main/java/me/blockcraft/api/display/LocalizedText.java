package me.blockcraft.api.display;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class LocalizedText {

    private record DisplayPair(TextDisplay english, Map<Player, Language> viewers, Predicate<Player> audience,
                               boolean owned, boolean shared) { }

    private static final Map<TextDisplay, DisplayPair> displays = new HashMap<>();
    private static final Map<TextDisplay, Entity> anchors = new HashMap<>();
    private static final Map<Player, java.util.Optional<Entity>> targets = new IdentityHashMap<>();

    private LocalizedText() { }

    public static TextDisplay spawn(Location at, Function<Language, Component> text, Consumer<TextDisplay> setup) {
        return spawn(at, text, setup, viewer -> true, true);
    }

    public static TextDisplay spawn(Location at, Function<Language, Component> text, Consumer<TextDisplay> setup, Predicate<Player> audience) {
        return spawn(at, text, setup, audience, false);
    }

    private static TextDisplay spawn(Location at, Function<Language, Component> text, Consumer<TextDisplay> setup,
                                     Predicate<Player> audience, boolean shared) {
        var german = spawn(at, text.apply(Language.GERMAN), setup);
        var english = spawn(at, text.apply(Language.ENGLISH), setup);
        displays.put(german, new DisplayPair(english, new IdentityHashMap<>(), audience, true, shared));
        return german;
    }

    /** A label above {@code anchor} for everyone who can see the anchor; a match recording keeps it while all can. */
    public static TextDisplay follow(Entity anchor, Function<Language, Component> title) {
        return follow(anchor, title, viewer -> true, true);
    }

    /** A label above {@code anchor} for the players {@code audience} picks; a match recording leaves it out. */
    public static TextDisplay follow(Entity anchor, Function<Language, Component> title, Predicate<Player> audience) {
        return follow(anchor, title, audience, false);
    }

    private static TextDisplay follow(Entity anchor, Function<Language, Component> title, Predicate<Player> audience, boolean shared) {
        var label = spawn(above(anchor), title, display -> {
            display.setBillboard(Display.Billboard.CENTER);
            display.setShadowed(true);
            display.setTeleportDuration(1);
        }, viewer -> viewer.canSee(anchor) && audience.test(viewer), shared);
        anchors.put(label, anchor);
        return label;
    }

    public static void followOnHover(Entity anchor, Function<Language, Component> title) {
        follow(anchor, title, viewer -> targets.computeIfAbsent(viewer, player -> {
            var range = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
            int distance = range == null ? 3 : (int) Math.ceil(range.getValue());
            return java.util.Optional.ofNullable(player.getTargetEntity(distance));
        }).filter(anchor::equals).isPresent(), false);
    }

    /**
     * Whether a match recording keeps {@code entity} now: the German half of a label every player is shown, unless it
     * follows a mob, which would move it in every sample, or an anchor that a player in its world cannot see.
     */
    public static boolean recordable(Entity entity) {
        var pair = displays.get(entity);
        if (pair == null || !pair.shared()) return false;
        var anchor = anchors.get(entity);
        return anchor == null || !(anchor instanceof Mob) && anchor.isVisibleByDefault()
                && anchor.getWorld().getPlayers().stream().allMatch(player -> player.canSee(anchor));
    }

    private static Location above(Entity entity) {
        return entity.getLocation().add(0, entity.getHeight() + 0.35, 0);
    }

    private static TextDisplay spawn(Location at, Component text, Consumer<TextDisplay> setup) {
        return at.getWorld().spawn(at, TextDisplay.class, display -> {
            setup.accept(display);
            display.text(text);
            display.setPersistent(false);
            display.setVisibleByDefault(false);
        });
    }

    public static void updatePersistent(TextDisplay display, Function<Language, Component> text, Consumer<TextDisplay> setup) {
        displays.computeIfAbsent(display, german -> {
            german.setVisibleByDefault(false);
            var english = spawn(german.getLocation(), text.apply(Language.ENGLISH), setup);
            return new DisplayPair(english, new IdentityHashMap<>(), viewer -> true, false, true);
        });
        update(display, text);
    }

    public static void update(TextDisplay display, Function<Language, Component> text) {
        display.text(text.apply(Language.GERMAN));
        displays.get(display).english().text(text.apply(Language.ENGLISH));
    }

    public static void configure(TextDisplay display, Consumer<TextDisplay> setup) {
        setup.accept(display);
        setup.accept(displays.get(display).english());
    }

    public static void tick(Plugin plugin) {
        tick(plugin, PaperLanguage::of);
    }

    static void tick(Plugin plugin, Function<Player, Language> languages) {
        targets.clear();
        var iterator = displays.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var german = entry.getKey();
            var pair = entry.getValue();
            var anchor = anchors.get(german);
            if (!german.isValid() || anchor != null && !anchor.isValid()) {
                if (german.isValid()) german.remove();
                pair.english().remove();
                anchors.remove(german);
                iterator.remove();
                continue;
            }
            if (anchor != null) {
                var location = above(anchor);
                configure(german, display -> {
                    if (!display.getLocation().equals(location)) display.teleport(location);
                });
            }
            var viewers = german.getWorld().getPlayers();
            for (var former : new ArrayList<>(pair.viewers().keySet())) {
                if (!former.isOnline() || !former.getWorld().equals(german.getWorld())) {
                    var language = pair.viewers().remove(former);
                    if (former.isOnline()) {
                        former.hideEntity(plugin, language == Language.ENGLISH ? pair.english() : german);
                    }
                }
            }
            for (var viewer : viewers) {
                if (!pair.audience().test(viewer)) {
                    if (pair.viewers().remove(viewer) != null) {
                        viewer.hideEntity(plugin, german);
                        viewer.hideEntity(plugin, pair.english());
                    }
                    continue;
                }
                var language = languages.apply(viewer);
                if (pair.viewers().put(viewer, language) != language) {
                    var english = language == Language.ENGLISH;
                    viewer.hideEntity(plugin, english ? german : pair.english());
                    viewer.showEntity(plugin, english ? pair.english() : german);
                }
            }
        }
    }

    public static void remove(TextDisplay display) {
        var pair = displays.remove(display);
        anchors.remove(display);
        display.remove();
        if (pair != null) pair.english().remove();
    }

    public static void close() {
        displays.forEach((german, pair) -> {
            if (pair.owned()) german.remove();
            else if (german.isValid()) german.setVisibleByDefault(true);
            pair.english().remove();
        });
        displays.clear();
        anchors.clear();
        targets.clear();
    }
}
