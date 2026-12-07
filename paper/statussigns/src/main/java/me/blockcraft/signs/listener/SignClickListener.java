package me.blockcraft.signs.listener;

import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.sound.Sounds;
import me.blockcraft.signs.sign.StatusSigns;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SignClickListener implements Listener {

    /** A held right-click repeats every four ticks; like the game figures, a sign answers it once. */
    private static final long CLICK_GAP_MILLIS = 1000L;

    private final Plugin plugin;
    private final StatusSigns signs;
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public SignClickListener(Plugin plugin, StatusSigns signs) {
        this.plugin = plugin;
        this.signs = signs;
    }

    /**
     * The lobby's protection denies only the sign block, so it cannot be dyed, waxed or edited; a click someone
     * cancelled outright, such as a frozen player's, also denies the item in hand.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null
                || event.useItemInHand() == Event.Result.DENY) {
            return;
        }
        signs.find(event.getClickedBlock().getLocation()).ifPresent(sign -> {
            event.setCancelled(true);
            var player = event.getPlayer();
            long now = System.currentTimeMillis();
            Long last = lastClick.put(player.getUniqueId(), now);
            if (last != null && now - last < CLICK_GAP_MILLIS) {
                return;
            }
            (signs.status(sign).clickable() ? Sounds.MENU_CLICK : Sounds.MENU_DENY).play(player);
            ProxyMessaging.play(plugin, player, sign.group());
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastClick.remove(event.getPlayer().getUniqueId());
    }
}
