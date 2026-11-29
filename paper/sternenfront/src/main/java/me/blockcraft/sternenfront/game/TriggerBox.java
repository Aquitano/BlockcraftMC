package me.blockcraft.sternenfront.game;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a click with a blaster meets while there are no {@link TriggerCells}: an interaction box around the player's
 * eyes that only they have. A 26.3 client ignores the attack button for half a second after a click into open air, but
 * not after one on an entity, so a single-shot blaster takes every click and an automatic one's hold reaches the cells
 * at once. Unlike a cell, an entity gets no outline under any renderer.
 * <p>
 * The box rides a display the server moves to the eyes each tick: a passenger follows its vehicle on the client, and
 * Grim checks no reach on a passenger. It is wide enough that the eyes stay inside while the server's idea of them lags
 * a sprint behind the client's.
 * <p>
 * The client puts a cell it looks out of a hair further off than a box it stands in, so the box would always win the
 * look. While the cells are there, the box is hidden from its player.
 */
public final class TriggerBox {

    private static final float SIZE = 2.5f;

    private record Box(ItemDisplay carrier, Interaction box) {

        void remove() {
            box.remove();
            carrier.remove();
        }
    }

    private final Plugin plugin;
    private final Map<UUID, Box> boxes = new HashMap<>();
    private final Set<UUID> hidden = new HashSet<>();

    public TriggerBox(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Moves the box to {@code player}'s eyes, where their clicks meet it unless {@code clickable} is false. */
    public void show(Player player, boolean clickable) {
        var at = player.getEyeLocation().subtract(0, SIZE / 2, 0);
        var shown = boxes.get(player.getUniqueId());
        if (shown != null && shown.carrier().isValid() && shown.carrier().getWorld().equals(at.getWorld())) {
            shown.carrier().teleport(at);
            if (clickable && hidden.remove(player.getUniqueId())) {
                player.showEntity(plugin, shown.box());
            } else if (!clickable && hidden.add(player.getUniqueId())) {
                player.hideEntity(plugin, shown.box());
            }
            return;
        }
        hide(player);
        var world = at.getWorld();
        var carrier = world.spawn(at, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.setVisibleByDefault(false);
        });
        var box = world.spawn(at, Interaction.class, interaction -> {
            interaction.setPersistent(false);
            interaction.setVisibleByDefault(false);
            interaction.setInteractionWidth(SIZE);
            interaction.setInteractionHeight(SIZE);
            interaction.setResponsive(false);
        });
        carrier.addPassenger(box);
        player.showEntity(plugin, carrier);
        if (clickable) {
            player.showEntity(plugin, box);
        } else {
            hidden.add(player.getUniqueId());
        }
        boxes.put(player.getUniqueId(), new Box(carrier, box));
    }

    public void hide(Player player) {
        forget(player.getUniqueId());
    }

    public boolean owns(Player player, Entity entity) {
        var shown = boxes.get(player.getUniqueId());
        return shown != null && shown.box().equals(entity);
    }

    public void forget(UUID player) {
        hidden.remove(player);
        var shown = boxes.remove(player);
        if (shown != null) {
            shown.remove();
        }
    }

    public void clear() {
        boxes.values().forEach(Box::remove);
        boxes.clear();
        hidden.clear();
    }
}
