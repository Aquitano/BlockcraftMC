package me.blockcraft.api.ignore;

import me.blockcraft.api.player.PlayerCache;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Whom each online player ignores, so chat can leave those players out. The proxy owns {@code bc_ignores}: the
 * list arrives with the player ({@link me.blockcraft.api.player.Arrivals}), and the proxy reports every later /ignore
 * over the plugin channel. Chat reads it off the main thread.
 */
public final class Ignores implements Listener {

    private final PlayerCache<UUID, Boolean> cache = new PlayerCache<>(false);

    public boolean ignores(Player player, Player other) {
        return cache.get(player.getUniqueId(), other.getUniqueId());
    }

    public void loaded(Player player, Set<UUID> ignored) {
        cache.load(player.getUniqueId(), ignored.stream().collect(Collectors.toMap(Function.identity(), account -> true)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.forget(event.getPlayer().getUniqueId());
    }

    public void update(Player player, UUID other, boolean ignoring) {
        cache.set(player.getUniqueId(), other, ignoring);
    }
}
