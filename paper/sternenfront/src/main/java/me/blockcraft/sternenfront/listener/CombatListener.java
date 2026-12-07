package me.blockcraft.sternenfront.listener;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import me.blockcraft.api.game.GamePhase;
import me.blockcraft.api.item.HotbarItem;
import me.blockcraft.api.world.BuildMode;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.sternenfront.combat.Combat;
import me.blockcraft.sternenfront.debug.BotDebug;
import me.blockcraft.sternenfront.game.Blaster;
import me.blockcraft.sternenfront.game.SternenfrontGame;
import me.blockcraft.sternenfront.game.SternenfrontItem;
import me.blockcraft.sternenfront.secret.Secrets;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * The round's controls the client mod leaves to the game: left click swings a blade and right click guards with it, a
 * rider's clicks fire their vehicle's gun, and F and Q use the first and second ability of the class or the hero. The mod
 * fires and aims a blaster itself and lets through a right click on a speeder or a block, so with a blaster in hand
 * a click here boards a speeder or uses a block. Only authored battlefield controls answer block clicks during a round.
 */
public final class CombatListener implements Listener {

    private final SternenfrontGame game;
    private final BuildMode buildMode;
    private final BotDebug botDebug;
    private final Secrets secrets;

    public CombatListener(SternenfrontGame game, BuildMode buildMode, BotDebug botDebug, Secrets secrets) {
        this.game = game;
        this.buildMode = buildMode;
        this.botDebug = botDebug;
        this.secrets = secrets;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        var player = event.getPlayer();
        if (!locked(player) || botDebug.enabled(player)) {
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        if (event.getAction() == Action.PHYSICAL) {
            event.setCancelled(true);
            return;
        }
        event.setUseItemInHand(Event.Result.DENY);
        if (!game.fighting() || event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) {
            return;
        }
        if (!rightClick(player, event.getClickedBlock())) {
            event.setUseItemInHand(Event.Result.ALLOW);
        }
    }

    /** A right click on {@code clicked}, or on nothing; false when it raises a blade, which the client then holds up. */
    private boolean rightClick(Player player, Block clicked) {
        if (clicked != null && secrets.use(player, clicked)) {
            return true;
        }
        if (game.speeders().fire(player)) {
            return true;
        }
        if (clicked != null && game.battlefield().use(player, clicked)) {
            return true;
        }
        if (Combat.holdsBlade(player)) {
            game.combat().raise(player);
            return false;
        }
        use(player, player.getInventory().getItemInMainHand());
        return true;
    }

    private void use(Player player, ItemStack item) {
        HotbarItem.of(item, SternenfrontItem.class).ifPresent(roundItem -> {
            switch (roundItem) {
                case DEPLOY -> game.deployment().openDeploy(player);
                case BLADE, SABER -> game.combat().raise(player);
            }
        });
    }

    /** Paper fires this once for each left click, whether it met air, a block or an entity. */
    @EventHandler
    public void onSwing(PlayerArmSwingEvent event) {
        var player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || !locked(player) || !game.fighting() || game.speeders().fire(player)) {
            return;
        }
        if (holdsBlaster(player)) {
            // The client mod fires a blaster, so a swing with one in hand is a click before the mod had its arsenal.
            event.setCancelled(true);
        } else if (!player.isHandRaised()) {
            game.swing(player);
        }
    }

    /** A blaster never punches. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (locked(event.getPlayer()) && holdsBlaster(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    private static boolean holdsBlaster(Player player) {
        return HotbarItem.of(player.getInventory().getItemInMainHand(), Blaster.class).isPresent();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        var player = event.getPlayer();
        if (!locked(player) || botDebug.enabled(player)) {
            return;
        }
        event.setCancelled(true);
        if (!game.fighting() || event.getHand() != EquipmentSlot.HAND
                || holdsBlaster(player) && game.speeders().board(player, event.getRightClicked())) {
            return;
        }
        if (!game.speeders().fire(player)) {
            use(player, player.getInventory().getItemInMainHand());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (locked(event.getPlayer())) {
            event.setCancelled(true);
            if (event.getPlayer().isSneaking() && game.strikeReady(event.getPlayer())) {
                game.throwStreakStrike(event.getPlayer());
            } else {
                game.useAbility(event.getPlayer(), 0);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent event) {
        if (locked(event.getPlayer())) {
            event.setCancelled(true);
            // A cancelled drop restores the weapon after this event, before the ability reads its slot.
            Tasks.sync(game.plugin(), () -> {
                if (event.getPlayer().isOnline() && locked(event.getPlayer())) {
                    game.useAbility(event.getPlayer(), 1);
                }
            });
        }
    }

    private boolean locked(Player player) {
        return game.phase() == GamePhase.INGAME && game.isPlaying(player) && !buildMode.isEnabled(player);
    }
}
