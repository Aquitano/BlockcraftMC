package me.blockcraft.lobby.listener;

import io.papermc.paper.event.packet.ClientTickEndEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.player.FreezeState;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.lobby.LobbyPermissions;
import me.blockcraft.lobby.activity.Parkour;
import me.blockcraft.lobby.config.LobbyConfig;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One boost per airtime when the jump key goes down in the air, and a launch for stepping onto a gold plate. Neither
 * hands out the flight flag. Both act when the client ends its tick and compare where the server then has the player
 * with where it had them a tick before: a move event runs before the server keeps the move, and a move shorter than a
 * sixteenth of a block raises no event at all.
 */
public final class DoubleJumpListener implements Listener {

    // Matches the vanilla supporting-block lookup.
    private static final double SUPPORT_REACH = 1.0E-6;

    private final LobbyConfig config;
    private final Parkour parkour;
    private final Map<UUID, Vector> pressedAt = new HashMap<>();
    private final Set<UUID> spent = new HashSet<>();
    private final Map<UUID, Cell> stoodIn = new HashMap<>();
    private final Set<UUID> interrupted = new HashSet<>();

    public DoubleJumpListener(LobbyConfig config, Parkour parkour) {
        this.config = config;
        this.parkour = parkour;
    }

    // The client sends its keys before the move they cause, and this event runs before the server takes the new keys:
    // a press on the ground still finds the player standing, so it stays the ordinary jump.
    @EventHandler
    public void onInput(PlayerInputEvent event) {
        Player player = event.getPlayer();
        if (event.getInput().isJump() && !player.getCurrentInput().isJump() && airborne(player)) {
            pressedAt.put(player.getUniqueId(), player.getLocation().toVector());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        stoodIn.put(event.getPlayer().getUniqueId(), Cell.of(event.getPlayer().getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        stoodIn.putIfAbsent(id, Cell.of(event.getFrom()));
        if (event.isCancelled()) {
            interrupted.add(id);
        }
    }

    // Also covers a move another listener rewrote, which the server carries out as a teleport.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent event) {
        interrupted.add(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onClientTickEnd(ClientTickEndEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        Vector pressed = pressedAt.remove(id);
        Location at = player.getLocation();
        Cell now = Cell.of(at);
        Cell before = stoodIn.put(id, now);
        if (interrupted.remove(id)) {
            return;
        }
        if (spent.contains(id) && supported(player)) {
            spent.remove(id);
        }
        if (before != null && !before.equals(now) && launch(player, at)) {
            return;
        }
        if (pressed == null || pressed.equals(at.toVector()) || !airborne(player) || !canDoubleJump(player)
                || parkour.claims(player, at) || frozen(player) || !spent.add(id)) {
            return;
        }
        player.setVelocity(at.getDirection().multiply(config.doubleJumpMultiply()).setY(config.doubleJumpHeight()));
        player.setFallDistance(0.0f);
        Sounds.DOUBLE_JUMP.play(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        pressedAt.remove(id);
        spent.remove(id);
        stoodIn.remove(id);
        interrupted.remove(id);
    }

    private boolean launch(Player player, Location at) {
        if (at.getBlock().getType() != Material.LIGHT_WEIGHTED_PRESSURE_PLATE || player.isFlying() || parkour.claims(player, at)
                || frozen(player)) {
            return false;
        }
        Vector velocity = at.getDirection().setY(config.jumpPadY()).multiply(config.jumpPadMultiply());
        if (velocity.length() > config.jumpPadMaxLength()) {
            return false;
        }
        Sounds.JUMP_PAD.play(player);
        player.getWorld().spawnParticle(Particle.CRIT, at, 10, 0.3, 0.3, 0.3, 0.1);
        player.setVelocity(velocity);
        return true;
    }

    private static boolean airborne(Player player) {
        return !player.isFlying() && !player.isGliding() && !player.isInsideVehicle() && !player.isInWater()
                && !player.isClimbing() && !player.isDead() && !supported(player);
    }

    // The ground flag is the client's own claim, so this asks the world what is under the feet instead.
    private static boolean supported(Player player) {
        BoundingBox body = player.getBoundingBox();
        return player.wouldCollideUsing(new BoundingBox(body.getMinX(), body.getMinY() - SUPPORT_REACH, body.getMinZ(),
                body.getMaxX(), body.getMinY(), body.getMaxZ()));
    }

    // Whoever may fly keeps the jump key for flying. The game mode and the grant are asked as well as the flag,
    // because the flag can be cleared while either still stands.
    private static boolean canDoubleJump(Player player) {
        return player.hasPermission(LobbyPermissions.DOUBLE_JUMP) && !player.getAllowFlight()
                && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR
                && !BlockcraftApi.get().flight().granted(player);
    }

    // Freezing rewrites move events, and a move too short for one would otherwise still reach an impulse here.
    private static boolean frozen(Player player) {
        FreezeState freeze = Bukkit.getServicesManager().load(FreezeState.class);
        return freeze != null && freeze.frozen(player);
    }

    private record Cell(UUID world, int x, int y, int z) {

        static Cell of(Location at) {
            return new Cell(at.getWorld().getUID(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }
    }
}
