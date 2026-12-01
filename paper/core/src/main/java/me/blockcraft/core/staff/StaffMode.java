package me.blockcraft.core.staff;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.audit.StaffAudit;
import me.blockcraft.api.game.Spectators;
import me.blockcraft.api.player.InventoryInspection;
import me.blockcraft.api.task.SerialTasks;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.report.ReportRepository;
import me.blockcraft.core.command.FreezeCommand;
import me.blockcraft.core.command.InvseeCommand;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Staff mode: vanished, flying, with a locked hotbar of moderation tools instead of the player's inventory.
 * The inventory is kept in memory and in {@code bc_staff_inventories}; leaving, quitting or rejoining this server
 * after a crash all hand it back.
 */
public final class StaffMode implements Listener {

    private static final String REPORTS_COMMAND = "reports";

    private record Session(ItemStack[] contents, boolean vanishedBefore, boolean flightBefore, boolean flightGrantedBefore) {
    }

    private record Spectating(GameMode gameMode, Location location, boolean allowFlight, boolean flying, UUID target) {
        Spectating watching(UUID nextTarget) {
            return new Spectating(gameMode, location, allowFlight, flying, nextTarget);
        }
    }

    private final Plugin plugin;
    private final Messages messages;
    private final VanishService vanish;
    private final FreezeService freeze;
    private final StaffInventoryRepository inventories;
    private final SerialTasks<UUID> writes;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, byte[]> pendingRestore = new ConcurrentHashMap<>();
    private final Random random = new Random();
    private final StaffAudit audit;
    private final PlayerInfo info;
    private final Map<UUID, Spectating> spectating = new HashMap<>();

    public StaffMode(Plugin plugin, Messages messages, VanishService vanish, FreezeService freeze, StaffInventoryRepository inventories,
                     StaffAudit audit, ReportRepository reports, PunishmentRepository punishments) {
        this.plugin = plugin;
        this.messages = messages;
        this.vanish = vanish;
        this.freeze = freeze;
        this.inventories = inventories;
        this.writes = new SerialTasks<>(plugin);
        this.audit = audit;
        this.info = new PlayerInfo(reports, punishments, messages);
    }

    public boolean isActive(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    /** Returns whether staff mode is active after the toggle. */
    public boolean toggle(Player player) {
        if (isActive(player)) {
            leave(player);
            audit.record(player, "staff.off");
            return false;
        }
        enter(player);
        audit.record(player, "staff.on");
        return true;
    }

    private void enter(Player player) {
        var uuid = player.getUniqueId();
        var contents = player.getInventory().getContents();
        var flight = BlockcraftApi.get().flight();
        sessions.put(uuid, new Session(contents, vanish.isVanished(player), player.getAllowFlight(), flight.granted(player)));
        byte[] serialized = ItemStack.serializeItemsAsBytes(contents);
        writes.run(uuid, () -> inventories.save(uuid, serialized));
        if (!vanish.isVanished(player)) {
            vanish.set(player, true);
        }
        player.getInventory().clear();
        StaffTool.giveAll(player, PaperLanguage.messages(messages, player));
        flight.set(player, true);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.sendMessage(PaperLanguage.messages(messages, player).get("staff.entered"));
    }

    private void leave(Player player) {
        var session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        restore(player, session);
        var uuid = player.getUniqueId();
        writes.run(uuid, () -> inventories.delete(uuid));
        if (!session.vanishedBefore()) {
            vanish.set(player, false);
        }
        player.sendMessage(PaperLanguage.messages(messages, player).get("staff.left"));
    }

    /** Vanish stays as it is: a quit may be a server switch, and the next server has already read it. */
    private void restore(Player player, Session session) {
        endSpectating(player);
        player.getInventory().setContents(session.contents());
        BlockcraftApi.get().flight().set(player, session.flightGrantedBefore());
        player.setAllowFlight(session.flightBefore());
        player.setFlying(false);
    }

    /** Runs while the plugin is disabled, when nothing can be queued any more, so the rows go synchronously. */
    public void close() {
        sessions.forEach((uuid, session) -> {
            var player = Bukkit.getPlayer(uuid);
            if (player != null) {
                restore(player, session);
            }
            try {
                inventories.delete(uuid);
            } catch (RuntimeException e) {
                plugin.getSLF4JLogger().warn("Could not delete the staff-mode inventory of {}", uuid, e);
            }
        });
        sessions.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        var uuid = event.getUniqueId();
        LoginLookup.run(plugin, messages, event, "staff-mode inventory", () -> inventories.find(uuid).ifPresentOrElse(
                contents -> pendingRestore.put(uuid, contents), () -> pendingRestore.remove(uuid)));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLoginResult(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            pendingRestore.remove(event.getUniqueId());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        byte[] saved = pendingRestore.remove(player.getUniqueId());
        if (saved == null) {
            return;
        }
        player.getInventory().setContents(ItemStack.deserializeItemsFromBytes(saved));
        var uuid = player.getUniqueId();
        writes.run(uuid, () -> inventories.delete(uuid));
        player.sendMessage(PaperLanguage.messages(messages, player).get("staff.inventory-restored"));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        var player = event.getPlayer();
        var uuid = player.getUniqueId();
        var session = sessions.remove(uuid);
        if (session != null) {
            restore(player, session);
            writes.run(uuid, () -> inventories.delete(uuid));
        } else {
            endSpectating(player);
        }
        var observers = spectating.entrySet().stream()
                .filter(entry -> entry.getValue().target().equals(uuid))
                .map(Map.Entry::getKey).toList();
        for (UUID observer : observers) {
            var staff = Bukkit.getPlayer(observer);
            if (staff != null) {
                endSpectating(staff);
                staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-target-left", Placeholder.unparsed("player", player.getName())));
            } else {
                spectating.remove(observer);
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        var player = event.getPlayer();
        if (!isActive(player) || event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        event.setCancelled(true);
        StaffTool.of(event.getItem()).ifPresent(tool -> {
            if (!mayUse(player, tool)) {
                return;
            }
            switch (tool) {
                case RANDOM -> teleportToRandomPlayer(player);
                case REPORTS -> openReports(player);
                case LEAVE -> toggle(player);
                default -> {
                }
            }
        });
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        var staff = event.getPlayer();
        if (!isActive(staff) || event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Player target)) {
            return;
        }
        event.setCancelled(true);
        StaffTool.of(staff.getInventory().getItemInMainHand()).ifPresent(tool -> {
            if (!mayUse(staff, tool)) {
                return;
            }
            switch (tool) {
                case FREEZE -> FreezeCommand.toggle(staff, target, freeze, audit, messages);
                case INVSEE -> InvseeCommand.open(staff, target, audit, messages);
                case INFO -> info.show(staff, target, () -> isActive(staff) && !freeze.isFrozen(staff) && StaffTool.INFO.permitted(staff));
                case SPECTATE -> spectate(staff, target);
                default -> {
                }
            }
        });
    }

    private boolean mayUse(Player staff, StaffTool tool) {
        if (freeze.isFrozen(staff)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("freeze.no-commands"));
            return false;
        }
        if (!tool.permitted(staff)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.tool-denied"));
            return false;
        }
        return true;
    }

    public void spectate(Player staff, Player target) {
        if (freeze.isFrozen(staff)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("freeze.no-commands"));
            return;
        }
        if (!isActive(staff)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-requires-staff"));
            return;
        }
        if (staff.equals(target)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("rank.self"));
            return;
        }
        if (!target.isOnline() || target.isDead() || !staff.canSee(target)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-unavailable"));
            return;
        }
        var uuid = staff.getUniqueId();
        var previous = spectating.get(uuid);
        var next = previous == null
                ? new Spectating(staff.getGameMode(), staff.getLocation(), staff.getAllowFlight(), staff.isFlying(), target.getUniqueId())
                : previous.watching(target.getUniqueId());
        if (!staff.teleport(target)) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-failed"));
            return;
        }
        spectating.put(uuid, next);
        staff.setGameMode(GameMode.SPECTATOR);
        if (staff.getGameMode() != GameMode.SPECTATOR) {
            endSpectating(staff);
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-failed"));
            return;
        }
        staff.setSpectatorTarget(target);
        if (!target.equals(staff.getSpectatorTarget())) {
            endSpectating(staff);
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-failed"));
            return;
        }
        audit.record(staff, "staff.spectate.start", target);
        staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spectating", Placeholder.unparsed("player", target.getName())));
    }

    public void stopSpectating(Player staff) {
        staff.sendMessage(PaperLanguage.messages(messages, staff).get(endSpectating(staff) ? "staff.spec-stopped" : "staff.spec-not-active"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        var staff = event.getPlayer();
        var session = spectating.get(staff.getUniqueId());
        if (session != null && session.target().equals(event.getSpectatorTarget().getUniqueId())) {
            Tasks.sync(plugin, () -> {
                if (staff.isOnline() && spectating.get(staff.getUniqueId()) == session && staff.getSpectatorTarget() == null) {
                    stopSpectating(staff);
                }
            });
        }
    }

    private boolean endSpectating(Player staff) {
        var previous = spectating.remove(staff.getUniqueId());
        if (previous == null) {
            return false;
        }
        if (staff.getGameMode() == GameMode.SPECTATOR) {
            staff.setSpectatorTarget(null);
        }
        staff.setGameMode(previous.gameMode());
        staff.setAllowFlight(previous.allowFlight());
        staff.setFlying(previous.flying());
        if (!previous.location().isWorldLoaded() || !staff.teleport(previous.location())) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.spec-return-failed"));
        }
        if (plugin.isEnabled()) {
            audit.record(staff, "staff.spectate.stop");
        }
        return true;
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isActive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isActive(player)) {
            return;
        }
        boolean inspection = InventoryInspection.permitted(player, event.getView().getTopInventory());
        boolean editsTarget = event.getClickedInventory() == event.getView().getTopInventory();
        boolean movesHotbar = switch (event.getAction()) {
            case MOVE_TO_OTHER_INVENTORY, HOTBAR_SWAP, HOTBAR_MOVE_AND_READD, COLLECT_TO_CURSOR -> true;
            default -> false;
        };
        if (!inspection || !editsTarget || movesHotbar) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && isActive(player)
                && (!InventoryInspection.permitted(player, event.getView().getTopInventory())
                || event.getRawSlots().stream().anyMatch(slot -> slot >= event.getView().getTopInventory().getSize()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isActive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    private void teleportToRandomPlayer(Player staff) {
        List<Player> candidates = Bukkit.getOnlinePlayers().stream()
                .filter(other -> !other.equals(staff) && !isActive(other) && !vanish.isVanished(other))
                .map(other -> (Player) other)
                .toList();
        if (candidates.isEmpty()) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.nobody-online"));
            return;
        }
        var playing = candidates.stream()
                .filter(other -> other.getGameMode() != GameMode.SPECTATOR && !Spectators.isWatching(other)).toList();
        var pool = playing.isEmpty() ? candidates : playing;
        var target = pool.get(random.nextInt(pool.size()));
        staff.sendMessage(PaperLanguage.messages(messages, staff).get(staff.teleport(target) ? "staff.teleported" : "staff.teleport-failed",
                Placeholder.unparsed("player", target.getName())));
    }

    private void openReports(Player staff) {
        if (Bukkit.getCommandMap().getCommand(REPORTS_COMMAND) == null) {
            staff.sendMessage(PaperLanguage.messages(messages, staff).get("staff.no-reports"));
            return;
        }
        staff.performCommand(REPORTS_COMMAND);
    }
}
