package me.blockcraft.zombies.game;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.world.BlocksChangedEvent;
import me.blockcraft.zombies.arena.ArenaMap;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * While a round runs, every player in the arena is told that each window's opening is barrier wherever the server has
 * air, so a broken window stops them as a wall would; the server keeps the air, so the horde climbs through. Whatever
 * update the server sends for one of those cells, a board broken or put back, a restore or a click on it, replaces the
 * barrier on the client, so each such cell is told again once the update is out.
 */
public final class WindowSeals implements Listener {

    private static final BlockData BARRIER = Material.BARRIER.createBlockData();
    /** A block set during a tick reaches clients with the chunk's changes at that tick's end, or the next one's. */
    private static final int AFTER_SERVER_UPDATE = 2;
    /** A click's own block updates go out as the server handles it, so the next tick comes after them. */
    private static final int AFTER_CLICK = 1;

    private final Plugin plugin;
    private final Supplier<ArenaMap> arena;
    private final Set<BlockPosition> pending = new LinkedHashSet<>();
    private World world;
    private Set<BlockPosition> cells = Set.of();
    private Map<Long, List<BlockPosition>> byChunk = Map.of();

    WindowSeals(Plugin plugin, Supplier<ArenaMap> arena) {
        this.plugin = plugin;
        this.arena = arena;
    }

    /** Finds the round's arena's openings and closes them for everyone already there. */
    void start() {
        var map = arena.get();
        world = map.world();
        cells = map.windows().stream()
                .flatMap(window -> window.opening(cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ()).getType().isAir()).stream())
                .collect(Collectors.toUnmodifiableSet());
        byChunk = cells.stream().collect(Collectors.groupingBy(cell -> Chunk.getChunkKey(cell.blockX() >> 4, cell.blockZ() >> 4)));
        world.getPlayers().forEach(player -> show(player, cells));
    }

    /** Shows everyone in the arena its real blocks again. */
    void stop() {
        if (world == null) {
            return;
        }
        var real = new HashMap<Position, BlockData>();
        cells.forEach(cell -> real.put(cell, world.getBlockData(cell.blockX(), cell.blockY(), cell.blockZ())));
        if (!real.isEmpty()) {
            world.getPlayers().forEach(player -> player.sendMultiBlockChange(real));
        }
        world = null;
        cells = Set.of();
        byChunk = Map.of();
        pending.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunk(PlayerChunkLoadEvent event) {
        if (event.getWorld().equals(world)) {
            show(event.getPlayer(), byChunk.getOrDefault(event.getChunk().getChunkKey(), List.of()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerPostRespawnEvent event) {
        var player = event.getPlayer();
        Tasks.later(plugin, AFTER_CLICK, () -> show(player, cells));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBlocksChanged(BlocksChangedEvent event) {
        if (world == null) {
            return;
        }
        var changed = event.blocks().stream().filter(block -> block.getWorld().equals(world))
                .map(block -> Position.block(block.getX(), block.getY(), block.getZ())).filter(cells::contains).toList();
        if (changed.isEmpty()) {
            return;
        }
        boolean idle = pending.isEmpty();
        pending.addAll(changed);
        if (idle) {
            Tasks.later(plugin, AFTER_SERVER_UPDATE, () -> {
                var due = List.copyOf(pending);
                pending.clear();
                if (world != null) {
                    world.getPlayers().forEach(player -> show(player, due));
                }
            });
        }
    }

    /** The server answers a click on a block with that block and the one beside the clicked face. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent event) {
        var block = event.getClickedBlock();
        if (block == null || !block.getWorld().equals(world)) {
            return;
        }
        var touched = new HashSet<BlockPosition>();
        for (var each : List.of(block, block.getRelative(event.getBlockFace()))) {
            var cell = Position.block(each.getX(), each.getY(), each.getZ());
            if (cells.contains(cell)) {
                touched.add(cell);
            }
        }
        if (!touched.isEmpty()) {
            var player = event.getPlayer();
            Tasks.later(plugin, AFTER_CLICK, () -> show(player, touched));
        }
    }

    private void show(Player player, Collection<BlockPosition> shown) {
        if (world == null || !player.isOnline() || !player.getWorld().equals(world)) {
            return;
        }
        var barriers = new HashMap<Position, BlockData>();
        shown.stream().filter(cell -> world.getBlockAt(cell.blockX(), cell.blockY(), cell.blockZ()).getType().isAir())
                .forEach(cell -> barriers.put(cell, BARRIER));
        if (!barriers.isEmpty()) {
            player.sendMultiBlockChange(barriers);
        }
    }
}
