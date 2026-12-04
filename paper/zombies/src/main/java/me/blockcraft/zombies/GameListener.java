package me.blockcraft.zombies;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.BlockChanges;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.api.world.MapSaveEvent;
import me.blockcraft.zombies.game.Blow;
import me.blockcraft.zombies.game.Boon;
import me.blockcraft.zombies.game.Survivor;
import me.blockcraft.zombies.game.ZombiesGame;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Event;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GameListener implements Listener {

    /**
     * How far above their feet a player's place is judged: a dirt path or a slab in a room's floor lowers the feet below
     * the room, and judging the feet there would hold the player in place for good.
     */
    private static final double BODY_HEIGHT = 0.5;

    private final Plugin plugin;
    private final ZombiesGame game;
    private final Map<UUID, Integer> knifeReady = new HashMap<>();
    /** The tick of a player's last drop or right click, whose arm swing follows it and is no thrust. */
    private final Map<UUID, Integer> usedAt = new HashMap<>();

    public GameListener(Plugin plugin, ZombiesGame game) {
        this.plugin = plugin;
        this.game = game;
    }

    /**
     * A window's barrier stops the client's own attack at the opening, so a knife's left click that hit nothing is traced
     * here on the server, where the opening is air; a real hit came first and set the cooldown.
     */
    private void stab(Player player) {
        if (game.weapons().stab(player, game.config().knifeDamage() * game.boon(player, Boon.BLADE, 1))) {
            knifeReady.put(player.getUniqueId(), game.tickNumber() + game.config().knifeCooldownTicks());
        }
    }

    private boolean knifeReady(Player player) {
        return game.fighting(player) && player.getInventory().getItemInMainHand().getType() == Material.IRON_SWORD
                && game.tickNumber() >= knifeReady.getOrDefault(player.getUniqueId(), 0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        knifeReady.remove(event.getPlayer().getUniqueId());
        usedAt.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onReadNote(PlayerInteractEvent event) {
        var block = event.getClickedBlock();
        var player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || building(player)
                || game.running() && !game.fighting(player)) {
            return;
        }
        game.arena().noteAt(block).ifPresent(note -> {
            event.setCancelled(true);
            game.notes().read(player, note, game.inWave());
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !game.running() || building(event.getPlayer())) {
            return;
        }
        if (event.useItemInHand() == Event.Result.DENY || event.hasBlock() && event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        var player = event.getPlayer();
        event.setCancelled(true);
        if (!game.fighting(player)) {
            return;
        }
        if (event.getAction().isRightClick()) {
            var block = event.getClickedBlock();
            if (block != null) {
                var door = game.arena().doorAt(block).filter(each -> !game.arena().opened(each));
                if (door.isPresent()) {
                    game.buyDoor(player, door.get());
                    return;
                }
                var station = game.arena().stationAt(block);
                if (station.isPresent()) {
                    game.openStation(player, station.get());
                    return;
                }
                if (game.useQuest(player, block)) {
                    return;
                }
            }
            if (game.grenades().holding(player)) {
                game.grenades().toss(player);
                return;
            }
            game.weapons().shoot(player, game.tickNumber());
        } else if (event.getAction().isLeftClick() && knifeReady(player)) {
            stab(player);
        } else if (event.getAction().isLeftClick()) {
            game.weapons().reload(player, game.tickNumber());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            event.setCancelled(true);
            if (game.fighting(player) && event instanceof EntityDamageByEntityEvent attack && game.enemies().contains(attack.getDamager())) {
                game.hurt(player, event.getFinalDamage());
            }
            return;
        }
        if (!game.enemies().contains(event.getEntity())) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent attack && attack.getDamager() instanceof Player player) {
            if (game.enemies().applyingDamage()) {
                return;
            }
            event.setCancelled(true);
            if (knifeReady(player) && event.getEntity() instanceof Mob mob) {
                knifeReady.put(player.getUniqueId(), game.tickNumber() + game.config().knifeCooldownTicks());
                game.enemies().hit(player, mob, game.config().knifeDamage() * game.boon(player, Boon.BLADE, 1), Blow.Kind.KNIFE);
            }
        } else {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (game.running() && game.weapons().held(event.getPlayer()).isPresent()) {
            event.setCancelled(true);
            game.weapons().reload(event.getPlayer(), game.tickNumber());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (game.running() && !building(event.getPlayer())) {
            event.setCancelled(true);
            if (event.getHand() != EquipmentSlot.HAND) {
                return;
            }
            var mystery = game.mysteryBox().stationOf(event.getRightClicked());
            if (mystery.isPresent()) {
                game.openStation(event.getPlayer(), mystery.get());
            } else {
                game.weapons().shoot(event.getPlayer(), game.tickNumber());
            }
        }
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (game.enemies().contains(event.getEntity()) && event.getTarget() != null
                && (!(event.getTarget() instanceof Player player) || !game.fighting(player) || !game.enemies().breached(event.getEntity()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEnemyDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Mob mob && game.enemies().contains(mob)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            var spot = game.enemies().dropSpot(mob);
            game.killed(game.enemies().killed(mob), mob, spot);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        event.deathMessage(null);
        event.getDrops().clear();
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        game.unexpectedDeath(event.getPlayer());
        Tasks.later(plugin, 1, () -> event.getPlayer().spigot().respawn());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        event.setRespawnLocation(game.running() ? game.arena().point("spawn") : game.lobbySpawn());
    }

    @EventHandler
    public void onPostRespawn(PlayerPostRespawnEvent event) {
        if (game.running() && game.survivor(event.getPlayer()) != null) {
            event.getPlayer().setGameMode(GameMode.SPECTATOR);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && game.running() && !building(event.getPlayer())) {
            game.sneaked(event.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        var player = event.getPlayer();
        if (!game.running() || building(player) || !event.hasChangedPosition()) {
            return;
        }
        var survivor = game.survivor(player);
        if (survivor == null || survivor.life() == Survivor.Life.OUT) {
            return;
        }
        if (game.downed(player) || !game.arena().enterable(event.getTo().clone().add(0, BODY_HEIGHT, 0))) {
            var to = event.getFrom().clone();
            to.setYaw(event.getTo().getYaw());
            to.setPitch(event.getTo().getPitch());
            event.setTo(to);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (event.isCancellable() && event.getEntity() instanceof Player player && game.keepsRiding(player, event.getDismounted())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (game.running() && game.survivor(event.getPlayer()) != null && event.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN
                && !game.arena().enterable(event.getTo().clone().add(0, BODY_HEIGHT, 0))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!building(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!building(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (game.running() && event.getWhoClicked() instanceof Player player && !building(player)) {
            if (!(event.getView().getTopInventory().getHolder(false) instanceof me.blockcraft.api.menu.Menu)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (game.running() && event.getWhoClicked() instanceof Player player && !building(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        usedAt.put(event.getPlayer().getUniqueId(), game.tickNumber());
        if (!building(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction().isRightClick()) {
            usedAt.put(event.getPlayer().getUniqueId(), game.tickNumber());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUseEntity(PlayerInteractEntityEvent event) {
        usedAt.put(event.getPlayer().getUniqueId(), game.tickNumber());
    }

    /**
     * Paper sends no click event for a swing whose server-side trace meets an enemy, as one in a window the client sees
     * sealed, so a knife swing that is no drop and no right click stabs from here.
     */
    @EventHandler
    public void onSwing(PlayerArmSwingEvent event) {
        var player = event.getPlayer();
        if (event.getHand() == EquipmentSlot.HAND && !building(player) && knifeReady(player) && usedAt.getOrDefault(player.getUniqueId(), -1) != game.tickNumber()) {
            stab(player);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (!building(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && !building(player)) {
            game.collect(player, event.getItem());
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        event.setCancelled(true);
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().clear();
    }

    @EventHandler
    public void onMapSave(MapSaveEvent event) {
        if (!event.world().equals(game.arena().world())) {
            return;
        }
        var current = game.arena().snapshot();
        game.arena().restoreBlocks();
        event.afterSave(() -> {
            current.forEach(state -> state.update(true, false));
            BlockChanges.announce(current.stream().map(BlockState::getBlock).toList());
        });
    }

    private static boolean building(Player player) {
        return BlockcraftApi.get().buildMode().isEnabled(player);
    }
}
