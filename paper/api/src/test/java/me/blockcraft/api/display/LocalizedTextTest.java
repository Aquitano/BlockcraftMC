package me.blockcraft.api.display;

import me.blockcraft.common.message.Language;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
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
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;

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
