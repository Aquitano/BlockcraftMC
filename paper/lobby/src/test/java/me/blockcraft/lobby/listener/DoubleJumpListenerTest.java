package me.blockcraft.lobby.listener;

import com.zaxxer.hikari.HikariDataSource;
import io.papermc.paper.event.packet.ClientTickEndEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.config.Locations;
import me.blockcraft.api.pack.ResourcePacks;
import me.blockcraft.api.player.FlightGrants;
import me.blockcraft.api.player.FreezeState;
import me.blockcraft.api.settings.PlayerSettings;
import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.common.config.YamlFile;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.QuietMode;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.LobbyPermissions;
import me.blockcraft.lobby.activity.Parkour;
import me.blockcraft.lobby.activity.ParkourRun;
import me.blockcraft.lobby.config.ActivitiesConfig;
import me.blockcraft.lobby.config.LobbyConfig;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class DoubleJumpListenerTest {

    private static final double FLOOR = 70;
    private static final double SLAB = 70.5;
    private static final Input JUMP = input(true);
    private static final Input RELEASED = input(false);

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final UUID id = UUID.randomUUID();
    private final UUID worldId = UUID.randomUUID();
    private final List<Vector> velocities = new ArrayList<>();
    private final World world = fake(World.class, (proxy, method, args) -> switch (method.getName()) {
        case "getUID" -> worldId;
        case "getName" -> "lobby";
        case "key", "getKey" -> NamespacedKey.minecraft("lobby");
        case "getBlockAt" -> block((Location) args[0]);
        case "spawnParticle" -> null;
        case "equals" -> proxy == args[0];
        case "hashCode" -> worldId.hashCode();
        default -> throw new AssertionError(method.getName());
    });
    private final Location position = new Location(world, 0.5, FLOOR, 0.5);
    private Input held = RELEASED;
    private boolean mayFly;
    private boolean frozen;
    private GameMode gameMode = GameMode.ADVENTURE;
    private final FlightGrants flight = new FlightGrants();
    private final Player player = fake(Player.class, (proxy, method, args) -> switch (method.getName()) {
        case "getUniqueId" -> id;
        case "getCurrentInput" -> held;
        case "getLocation" -> position.clone();
        case "getWorld" -> world;
        case "getBoundingBox" -> BoundingBox.of(position.clone().add(0, 0.9, 0), 0.3, 0.9, 0.3);
        case "wouldCollideUsing" -> ground().stream().anyMatch(((BoundingBox) args[0])::overlaps);
        case "getAllowFlight" -> mayFly;
        case "getGameMode" -> gameMode;
        case "hasPermission" -> args[0].equals(LobbyPermissions.DOUBLE_JUMP);
        case "isFlying", "isGliding", "isInsideVehicle", "isInWater", "isClimbing", "isDead" -> false;
        case "setVelocity" -> velocities.add((Vector) args[0]);
        case "setFallDistance", "playSound" -> null;
        default -> throw new AssertionError(method.getName());
    });
    private LobbyConfig config;
    private Parkour parkour;
    private DoubleJumpListener listener;
    private Object previousServer;
    private Object previousApi;

    @Before
    public void setUp() throws Exception {
        previousServer = serverField().get(null);
        previousApi = apiField().get(null);
        var scheduler = fake(BukkitScheduler.class, (proxy, method, args) -> null);
        var services = fake(ServicesManager.class, (proxy, method, args) -> switch (method.getName()) {
            case "load" -> (FreezeState) asked -> frozen;
            default -> throw new AssertionError(method.getName());
        });
        var server = fake(Server.class, (proxy, method, args) -> switch (method.getName()) {
            case "getWorld" -> world;
            case "getServicesManager" -> services;
            case "getScheduler" -> scheduler;
            default -> throw new AssertionError(method.getName());
        });
        serverField().set(null, server);
        var plugin = fake(Plugin.class, (proxy, method, args) -> server);
        var statement = fake(PreparedStatement.class, (proxy, method, args) -> method.getName().equals("executeUpdate") ? 0 : null);
        var connection = fake(Connection.class, (proxy, method, args) -> method.getName().equals("prepareStatement") ? statement : null);
        var database = Database.class.getDeclaredConstructor(HikariDataSource.class, QuietMode.class);
        database.setAccessible(true);
        var db = database.newInstance(new HikariDataSource() {
            @Override public Connection getConnection() { return connection; }
        }, new QuietMode(Duration.ZERO));
        var messages = Messages.load(folder.newFolder().toPath(), () -> new ByteArrayInputStream(new byte[0]));
        var values = Arrays.stream(BlockcraftApi.class.getRecordComponents()).map(component -> switch (component.getName()) {
            case "database" -> db;
            case "settings" -> new PlayerSettings(plugin, null, messages);
            case "resourcePack" -> new ResourcePacks(messages);
            case "flight" -> flight;
            default -> null;
        }).toArray();
        apiField().set(null, BlockcraftApi.class.getDeclaredConstructors()[0].newInstance(values));
        var yaml = StrictConfig.of("config.yml", YamlFile.load(DoubleJumpListenerTest.class.getResourceAsStream("/config.yml")));
        config = LobbyConfig.from(yaml);
        var locations = Locations.load(folder.newFolder().toPath().resolve("locations.yml"));
        locations.set("parkour-finish", new Location(world, 5.5, FLOOR, 9.5));
        parkour = new Parkour(plugin, locations, ActivitiesConfig.from(yaml.section("activities")), messages);
        listener = new DoubleJumpListener(config, parkour);
    }

    @After
    public void tearDown() throws Exception {
        serverField().set(null, previousServer);
        apiField().set(null, previousApi);
    }

    @Test
    public void aPressInTheAirBoostsOncePerAirtime() {
        clientTick(JUMP, FLOOR + 0.42);
        assertEquals("the press on the ground is the ordinary jump", List.of(), velocities);
        clientTick(null, FLOOR + 0.75);
        assertEquals("a held key is not a new press", List.of(), velocities);

        clientTick(RELEASED, FLOOR + 1.0);
        clientTick(JUMP, FLOOR + 1.17);
        assertEquals(List.of(position.getDirection().multiply(config.doubleJumpMultiply()).setY(config.doubleJumpHeight())), velocities);

        clientTick(RELEASED, FLOOR + 1.6);
        clientTick(JUMP, FLOOR + 1.9);
        assertEquals("the boost is spent until the player stands again", 1, velocities.size());

        clientTick(RELEASED, FLOOR);
        clientTick(JUMP, FLOOR + 0.42);
        clientTick(RELEASED, FLOOR + 0.75);
        clientTick(JUMP, FLOOR + 1.0);
        assertEquals(2, velocities.size());
    }

    @Test
    public void aTapAtTheApexBoostsThoughTheMoveIsTooShortForAMoveEvent() {
        position.setY(FLOOR + 1.248);
        clientTick(JUMP, FLOOR + 1.251);
        clientTick(RELEASED, FLOOR + 1.176);
        assertEquals(1, velocities.size());
    }

    @Test
    public void passingJustAboveASlabDoesNotRearmTheBoost() {
        position.set(2.5, SLAB + 0.2, 0.5);
        clientTick(JUMP, SLAB + 0.3);
        assertEquals(1, velocities.size());

        position.setX(3.5);
        clientTick(RELEASED, SLAB + 0.005);
        clientTick(null, SLAB + 0.1);
        clientTick(JUMP, SLAB + 0.2);
        assertEquals(1, velocities.size());
    }

    @Test
    public void aPressThatEndsOnSupportOrGoesNowhereDoesNotBoost() {
        position.setY(SLAB + 0.2);
        position.setX(3.5);
        clientTick(JUMP, SLAB);
        assertEquals("landing on a slab", List.of(), velocities);

        position.setY(FLOOR + 0.2);
        position.setX(0.5);
        clientTick(JUMP, FLOOR + 0.2);
        assertEquals("the player did not move", List.of(), velocities);

        clientTick(RELEASED, FLOOR + 0.2);
        press(JUMP);
        var rejected = new PlayerMoveEvent(player, position.clone().add(0, 0.03, 0), position.clone().add(0, 0.3, 0));
        rejected.setCancelled(true);
        listener.onMove(rejected);
        position.add(0, 0.03, 0);
        endTick();
        assertEquals("the server put the player back", List.of(), velocities);

        clientTick(RELEASED, FLOOR + 0.2);
        clientTick(JUMP, FLOOR + 0.15);
        assertEquals("a block close below is not support", 1, velocities.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void flightAFreezeAndAParkourRunKeepTheJumpKey() throws Exception {
        position.setY(FLOOR + 1.0);
        mayFly = true;
        pressInTheAir();
        mayFly = false;
        gameMode = GameMode.CREATIVE;
        pressInTheAir();
        gameMode = GameMode.ADVENTURE;
        flight.set(player, true);
        pressInTheAir();
        flight.set(player, false);
        frozen = true;
        pressInTheAir();
        frozen = false;
        var runs = Parkour.class.getDeclaredField("runs");
        runs.setAccessible(true);
        var running = (Map<UUID, ParkourRun>) runs.get(parkour);
        running.put(id, new ParkourRun(System.nanoTime()));
        pressInTheAir();
        assertEquals(List.of(), velocities);

        running.remove(id);
        pressInTheAir();
        assertEquals(1, velocities.size());
    }

    @Test
    public void aPadLaunchesOncePerEntryTheServerKept() {
        var beside = new Location(world, 4.5, FLOOR, 5.5);
        var pad = new Location(world, 5.5, FLOOR, 5.5);

        walk(beside, pad, pad);
        assertEquals(List.of(pad.getDirection().setY(config.jumpPadY()).multiply(config.jumpPadMultiply())), velocities);
        walk(pad, pad.clone().add(0.2, 0, 0.2), pad);
        assertEquals("standing on the pad", 1, velocities.size());

        walk(beside, pad, beside);
        assertEquals("the server dropped the move", 1, velocities.size());

        listener.onMove(new PlayerMoveEvent(player, beside, pad));
        listener.onTeleport(new PlayerTeleportEvent(player, beside, pad));
        position.set(pad.getX(), pad.getY(), pad.getZ());
        endTick();
        assertEquals("a teleport onto the pad", 1, velocities.size());

        var finish = new Location(world, 5.5, FLOOR, 9.5);
        walk(finish.clone().add(-1, 0, 0), finish, finish);
        assertEquals("the parkour finish plate", 1, velocities.size());

        walk(beside, pad, pad);
        assertEquals(2, velocities.size());
    }

    @Test
    public void aStepTooShortForAMoveEventStillLaunches() {
        position.set(4.98, FLOOR, 5.5);
        listener.onJoin(new PlayerJoinEvent(player, Component.empty()));
        position.setX(5.01);
        endTick();
        assertEquals(1, velocities.size());
        position.setX(5.02);
        endTick();
        assertEquals("standing on the pad", 1, velocities.size());

        position.setX(4.98);
        endTick();
        frozen = true;
        position.setX(5.01);
        endTick();
        assertEquals("a frozen player", 1, velocities.size());
    }

    @Test
    public void landingOnAPadGivesTheBoostBack() {
        position.set(4.5, FLOOR + 0.6, 5.5);
        clientTick(JUMP, FLOOR + 0.9);
        assertEquals(1, velocities.size());

        press(RELEASED);
        position.set(5.5, FLOOR, 5.5);
        endTick();
        assertEquals("the pad launches", 2, velocities.size());

        clientTick(null, FLOOR + 0.4);
        clientTick(JUMP, FLOOR + 0.7);
        assertEquals("the launch is a new airtime", 3, velocities.size());
    }

    private void pressInTheAir() {
        clientTick(RELEASED, position.getY() + 0.1);
        clientTick(JUMP, position.getY() + 0.1);
    }

    /** A client tick as the server sees it: the keys, then the move, then the end of the tick. */
    private void clientTick(Input input, double y) {
        if (input != null) {
            press(input);
        }
        position.setY(y);
        endTick();
    }

    private void press(Input input) {
        listener.onInput(new PlayerInputEvent(player, input));
        held = input;
    }

    private void walk(Location from, Location to, Location kept) {
        listener.onMove(new PlayerMoveEvent(player, from, to));
        position.set(kept.getX(), kept.getY(), kept.getZ());
        endTick();
    }

    private void endTick() {
        listener.onClientTickEnd(new ClientTickEndEvent(player));
    }

    private static List<BoundingBox> ground() {
        return List.of(new BoundingBox(-8, FLOOR - 1, -8, 8, FLOOR, 8), new BoundingBox(3, FLOOR, 0, 4, SLAB, 1));
    }

    private Block block(Location at) {
        boolean pad = at.getBlockX() == 5 && at.getBlockY() == FLOOR && (at.getBlockZ() == 5 || at.getBlockZ() == 9);
        return fake(Block.class, (proxy, method, args) -> switch (method.getName()) {
            case "getType" -> pad ? Material.LIGHT_WEIGHTED_PRESSURE_PLATE : Material.AIR;
            default -> throw new AssertionError(method.getName());
        });
    }

    private static Input input(boolean jump) {
        return fake(Input.class, (proxy, method, args) -> switch (method.getName()) {
            case "isJump" -> jump;
            default -> throw new AssertionError(method.getName());
        });
    }

    private static Field serverField() throws NoSuchFieldException {
        var field = Bukkit.class.getDeclaredField("server");
        field.setAccessible(true);
        return field;
    }

    private static Field apiField() throws NoSuchFieldException {
        var field = BlockcraftApi.class.getDeclaredField("instance");
        field.setAccessible(true);
        return field;
    }

    private static <T> T fake(Class<T> type, InvocationHandler calls) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, calls));
    }
}
