package me.blockcraft.api.display;

import me.blockcraft.common.message.Language;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Zombie;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalizedTextTest {

    @Test
    public void twoViewersSeeOneLabelEachAndSwitchWithoutChangingTheAudience() {
        var viewers = new ArrayList<Player>();
        var displays = new ArrayList<TextDisplay>();
        var visible = new IdentityHashMap<Player, List<TextDisplay>>();
        var world = World.class.cast(Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getPlayers" -> viewers;
                    case "equals" -> self == args[0];
                    case "spawn" -> {
                        var display = textDisplay((World) self);
                        @SuppressWarnings("unchecked")
                        var setup = (Consumer<TextDisplay>) args[2];
                        setup.accept(display);
                        displays.add(display);
                        yield display;
                    }
                    default -> throw new AssertionError(method);
                }));
        var currentWorld = new AtomicReference<>(world);
        var german = viewer(currentWorld::get, visible);
        var english = viewer(() -> world, visible);
        var excluded = viewer(() -> world, visible);
        var showGermanViewer = new AtomicBoolean(true);
        viewers.addAll(List.of(german, english, excluded));
        var selected = new IdentityHashMap<Player, Language>();
        selected.put(german, Language.resolve(Optional.of("de"), Locale.ENGLISH));
        selected.put(english, Language.resolve(Optional.of("en"), Locale.GERMAN));

        try {
            LocalizedText.spawn(new Location(world, 0, 0, 0), language -> Component.text(language.key()),
                    display -> { }, viewer -> viewer != excluded && (viewer != german || showGermanViewer.get()));
            LocalizedText.tick(null, selected::get);

            assertEquals(List.of(displays.getFirst()), visible.get(german));
            assertEquals(List.of(displays.getLast()), visible.get(english));
            assertEquals(List.of(), visible.get(excluded));

            selected.put(german, Language.ENGLISH);
            LocalizedText.tick(null, selected::get);
            assertEquals(List.of(displays.getLast()), visible.get(german));
            assertEquals(List.of(displays.getLast()), visible.get(english));

            var otherWorld = World.class.cast(Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                    (self, method, args) -> self == args[0]));
            currentWorld.set(otherWorld);
            viewers.removeIf(viewer -> viewer == german);
            LocalizedText.tick(null, selected::get);
            showGermanViewer.set(false);
            currentWorld.set(world);
            viewers.add(german);
            LocalizedText.tick(null, selected::get);
            assertEquals(List.of(), visible.get(german));
        } finally {
            LocalizedText.close();
        }
    }

    @Test
    public void aRecordingKeepsTheGermanHalfOfPublicLabelsThatDoNotFollowAMobOrAHiddenAnchor() {
        var spawned = new ArrayList<TextDisplay>();
        var at = new Location(labelWorld(List.of(), spawned), 0, 0, 0);
        var item = anchor(Item.class, at, true);
        var hiddenItem = anchor(Item.class, at, false);
        var zombie = anchor(Zombie.class, at, true);
        Function<Language, Component> text = language -> Component.text(language.key());

        try {
            var label = LocalizedText.spawn(at, text, display -> { });
            var english = spawned.getLast();
            var personal = LocalizedText.spawn(at, text, display -> { }, viewer -> false);
            var dropped = LocalizedText.follow(item, text);
            var chosen = LocalizedText.follow(item, text, viewer -> true);
            var behindHiddenAnchor = LocalizedText.follow(hiddenItem, text);
            var enemy = LocalizedText.follow(zombie, text);
            LocalizedText.followOnHover(item, text);
            var hovered = spawned.get(spawned.size() - 2);

            assertTrue(LocalizedText.recordable(label));
            assertFalse(LocalizedText.recordable(english));
            assertFalse(LocalizedText.recordable(personal));
            assertTrue(LocalizedText.recordable(dropped));
            assertFalse(LocalizedText.recordable(chosen));
            assertFalse(LocalizedText.recordable(behindHiddenAnchor));
            assertFalse(LocalizedText.recordable(enemy));
            assertFalse(LocalizedText.recordable(hovered));
        } finally {
            LocalizedText.close();
        }
    }

    @Test
    public void aRecordingLeavesOutAPublicFollowerWhileItsAnchorIsHiddenFromAPlayer() {
        var seesAnchor = new AtomicBoolean(true);
        var player = Player.class.cast(Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "canSee" -> seesAnchor.get();
                    default -> throw new AssertionError(method);
                }));
        var at = new Location(labelWorld(List.of(player), new ArrayList<>()), 0, 0, 0);

        try {
            var label = LocalizedText.follow(anchor(Item.class, at, true), language -> Component.text(language.key()));
            assertTrue(LocalizedText.recordable(label));
            seesAnchor.set(false);
            assertFalse(LocalizedText.recordable(label));
            seesAnchor.set(true);
            assertTrue(LocalizedText.recordable(label));
        } finally {
            LocalizedText.close();
        }
    }

    private static World labelWorld(List<Player> players, List<TextDisplay> spawned) {
        return World.class.cast(Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (self, method, args) -> switch (method.getName()) {
                    case "spawn" -> {
                        var display = TextDisplay.class.cast(Proxy.newProxyInstance(TextDisplay.class.getClassLoader(),
                                new Class<?>[]{TextDisplay.class}, (entity, accessor, values) -> switch (accessor.getName()) {
                                    case "hashCode" -> System.identityHashCode(entity);
                                    case "equals" -> entity == values[0];
                                    default -> null;
                                }));
                        @SuppressWarnings("unchecked")
                        var setup = (Consumer<TextDisplay>) args[2];
                        setup.accept(display);
                        spawned.add(display);
                        yield display;
                    }
                    case "getPlayers" -> players;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new AssertionError(method);
                }));
    }

    private static <T extends Entity> T anchor(Class<T> type, Location at, boolean visibleByDefault) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (self, method, args) -> switch (method.getName()) {
                    case "getLocation" -> at.clone();
                    case "getWorld" -> at.getWorld();
                    case "getHeight" -> 1.0;
                    case "isVisibleByDefault" -> visibleByDefault;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new AssertionError(method);
                }));
    }

    private static TextDisplay textDisplay(World world) {
        return TextDisplay.class.cast(Proxy.newProxyInstance(TextDisplay.class.getClassLoader(), new Class<?>[]{TextDisplay.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "isValid" -> true;
                    case "text", "setPersistent", "setVisibleByDefault", "remove" -> null;
                    default -> throw new AssertionError(method);
                }));
    }

    private static Player viewer(Supplier<World> world, Map<Player, List<TextDisplay>> all) {
        var visible = new ArrayList<TextDisplay>();
        var player = Player.class.cast(Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world.get();
                    case "isOnline" -> true;
                    case "showEntity" -> { visible.add((TextDisplay) args[1]); yield null; }
                    case "hideEntity" -> { visible.remove(args[1]); yield null; }
                    default -> throw new AssertionError(method);
                }));
        all.put(player, visible);
        return player;
    }
}
