package me.blockcraft.api.game;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.common.network.ServerIdentity;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class RoundQuitTest {

    private Field apiField;
    private Field serverField;
    private Object originalApi;
    private Object originalServer;
    private Round round;
    private Set<UUID> roster;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        var apiArgs = Arrays.stream(BlockcraftApi.class.getRecordComponents())
                .map(component -> component.getName().equals("server") ? new ServerIdentity("skywars-test", "skywars", "localhost", 25565) : null)
                .toArray();
        apiField = BlockcraftApi.class.getDeclaredField("instance");
        serverField = Bukkit.class.getDeclaredField("server");
        apiField.setAccessible(true);
        serverField.setAccessible(true);
        originalApi = apiField.get(null);
        originalServer = serverField.get(null);
        apiField.set(null, BlockcraftApi.class.getDeclaredConstructors()[0].newInstance(apiArgs));
        serverField.set(null, server());
        var plugin = fake(Plugin.class, (proxy, method, args) -> {
            throw new AssertionError(method.getName());
        });
        round = new Round(plugin, null, null, 8, new GameConfig(2, 60, 1, 30, 50, true, "", 0, 1, 20));
        var phase = Round.class.getDeclaredField("phase");
        phase.setAccessible(true);
        phase.set(round, GamePhase.INGAME);
        var players = Round.class.getDeclaredField("players");
        players.setAccessible(true);
        roster = (Set<UUID>) players.get(round);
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
    public void theDeathAQuitCausesIsKnownAsAQuitAndNoOtherDeathIs() {
        var quittingAtDeath = new ArrayList<Boolean>();
        var quitter = player(quittingAtDeath);
        var fighter = player(new ArrayList<>());
        roster.add(quitter.getUniqueId());
        roster.add(fighter.getUniqueId());

        round.dieOnQuit(quitter);

        assertEquals(List.of(true), quittingAtDeath);
        assertFalse(round.quitting(quitter));
        assertFalse(round.quitting(fighter));
    }

    private Player player(List<Boolean> quittingAtDeath) {
        var id = UUID.randomUUID();
        return fake(Player.class, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "isDead" -> false;
            case "setHealth" -> { quittingAtDeath.add(round.quitting((Player) proxy)); yield null; }
            case "hashCode" -> id.hashCode();
            case "equals" -> proxy == args[0];
            default -> throw new AssertionError(method.getName());
        });
    }

    private static Server server() {
        var task = fake(BukkitTask.class, (proxy, method, args) -> {
            throw new AssertionError(method.getName());
        });
        var scheduler = fake(BukkitScheduler.class, (proxy, method, args) -> switch (method.getName()) {
            case "runTaskAsynchronously" -> task;
            default -> throw new AssertionError(method.getName());
        });
        var manager = fake(PluginManager.class, (proxy, method, args) -> switch (method.getName()) {
            case "registerEvents" -> null;
            default -> throw new AssertionError(method.getName());
        });
        return fake(Server.class, (proxy, method, args) -> switch (method.getName()) {
            case "getScheduler" -> scheduler;
            case "getPluginManager" -> manager;
            case "isPrimaryThread" -> true;
            default -> throw new AssertionError(method.getName());
        });
    }

    private static <T> T fake(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
