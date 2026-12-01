package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PlayerSettings;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ServerIdentity;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LobbyCountdownTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final Fixture fixture = new Fixture();
    private Field apiField;
    private Field serverField;
    private Object originalApi;
    private Object originalServer;
    private Messages messages;
    private Set<UUID> roster;
    private LobbyCountdown countdown;
    private int starts;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        messages = Messages.load(folder.newFolder().toPath(), () -> getClass().getResourceAsStream("/messages.yml"),
                () -> getClass().getResourceAsStream("/messages.en.yml"));
        var apiArgs = Arrays.stream(BlockcraftApi.class.getRecordComponents()).map(component -> switch (component.getName()) {
            case "messages" -> messages;
            case "settings" -> new PlayerSettings(fixture.plugin, null, messages);
            case "server" -> new ServerIdentity("bedwars-test", "bedwars", "localhost", 25565);
            default -> null;
        }).toArray();
        var api = BlockcraftApi.class.getDeclaredConstructors()[0].newInstance(apiArgs);
        apiField = BlockcraftApi.class.getDeclaredField("instance");
        serverField = Bukkit.class.getDeclaredField("server");
        apiField.setAccessible(true);
        serverField.setAccessible(true);
        originalApi = apiField.get(null);
        originalServer = serverField.get(null);
        apiField.set(null, api);
        serverField.set(null, fixture.server);
        var config = new GameConfig(2, 60, 1, 30, 50, true, "", 0, 1, 20);
        var arena = new Arena(messages, null);
        var round = new Round(fixture.plugin, arena, null, 8, config);
        var rosterField = Round.class.getDeclaredField("players");
        rosterField.setAccessible(true);
        roster = (Set<UUID>) rosterField.get(round);
        countdown = new LobbyCountdown(fixture.plugin, round, config, () -> starts++);
    }

    @After
    public void restoreGlobals() throws Exception {
        if (apiField != null) {
            apiField.set(null, originalApi);
        }
        if (serverField != null) {
            serverField.set(null, originalServer);
        }
    }

    @Test
    public void aRejectedStartRequestKeepsTheOriginalPlayerMinimum() {
        roster.add(UUID.randomUUID());
        var leaver = UUID.randomUUID();
        roster.add(leaver);

        countdown.forceStart(fixture.requester, 1);
        countdown.forceStart(fixture.requester);
        roster.remove(leaver);
        fixture.tick.run();

        assertEquals(List.of(messages.get("start.shortened"), messages.get("start.too-late")), fixture.replies);
        assertEquals(1, starts);
    }

    @Test
    public void takingBackReadinessOnlyCancelsAnAutomaticStart() {
        roster.add(UUID.randomUUID());
        roster.add(UUID.randomUUID());
        countdown.start();
        assertTrue(countdown.isRunning());
        countdown.cancelUnlessForced();
        assertFalse(countdown.isRunning());

        countdown.forceStart(fixture.requester);
        countdown.cancelUnlessForced();
        assertTrue(countdown.isRunning());
        fixture.tick.run();
        assertEquals(1, starts);
    }

    @Test
    public void theSameRoundStartIsAnnouncedInEachViewersLanguage() {
        var englishReplies = new ArrayList<Component>();
        var english = fixture.viewer(Locale.UK, englishReplies);
        fixture.listeners = Set.of(fixture.requester, english);

        new Arena(messages, null).announceStarted();

        assertEquals(List.of(messages.get("arena.started")), fixture.replies);
        assertEquals(List.of(messages.forLanguage(Language.ENGLISH).get("arena.started")), englishReplies);
    }

    private static final class Fixture {
        private final List<Component> replies = new ArrayList<>();
        private Runnable tick;
        private final Plugin plugin = fake(Plugin.class, (proxy, method, args) -> {
            throw new AssertionError(method.getName());
        });
        private Set<CommandSender> listeners = Set.of();
        private final Player requester = viewer(Locale.GERMAN, replies);

        private Player viewer(Locale locale, List<Component> replies) {
            var id = UUID.randomUUID();
            return fake(Player.class, (proxy, method, args) -> switch (method.getName()) {
                case "getUniqueId" -> id;
                case "locale" -> locale;
                case "hasPermission" -> true;
                case "hashCode" -> id.hashCode();
                case "equals" -> proxy == args[0];
                case "sendMessage" -> { replies.add((Component) args[0]); yield null; }
                default -> throw new AssertionError(method.getName());
            });
        }

        private final BukkitTask task = fake(BukkitTask.class, (proxy, method, args) -> switch (method.getName()) {
            case "cancel" -> null;
            default -> throw new AssertionError(method.getName());
        });
        private final BukkitScheduler scheduler = fake(BukkitScheduler.class, (proxy, method, args) -> switch (method.getName()) {
            case "runTaskTimer" -> { tick = (Runnable) args[1]; yield task; }
            case "runTaskAsynchronously" -> task;
            default -> throw new AssertionError(method.getName());
        });
        private final PluginManager manager = fake(PluginManager.class, (proxy, method, args) -> switch (method.getName()) {
            case "registerEvents", "callEvent" -> null;
            case "getPermissionSubscriptions" -> listeners;
            default -> throw new AssertionError(method.getName());
        });
        private final Server server = fake(Server.class, (proxy, method, args) -> switch (method.getName()) {
            case "getScheduler" -> scheduler;
            case "getOnlinePlayers" -> List.of();
            case "isPrimaryThread" -> true;
            case "getPluginManager" -> manager;
            case "showBossBar", "hideBossBar" -> null;
            case "broadcast" -> 0;
            default -> throw new AssertionError(method.getName());
        });
    }

    private static <T> T fake(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
