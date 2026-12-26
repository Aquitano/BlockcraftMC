package me.blockcraft.api.player;

import me.blockcraft.api.ignore.Ignores;
import me.blockcraft.api.settings.PlayerSettings;
import me.blockcraft.api.vanish.VanishedPlayers;
import me.blockcraft.api.xp.Xp;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.player.ArrivalRepository;
import me.blockcraft.common.player.ArrivalRepository.Arrival;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Everything this server reads about a player before they are in, in one statement during the async pre-login, which
 * runs again on every server switch: whether they arrive vanished or frozen, a staff-mode inventory to hand back, and
 * the settings, XP, ignores and nick the join puts in place. The same statement opens the coin account on first sight.
 * A vanished staffer must never arrive visible and a frozen player must not walk free, so a failed read turns the
 * login away. The arrival stays readable until the player leaves, as it was when they came.
 */
public final class Arrivals implements Listener {

    private final Plugin plugin;
    private final ArrivalRepository repository;
    private final int startingCoins;
    private final Messages messages;
    private final VanishedPlayers vanished;
    private final PlayerSettings settings;
    private final Xp xp;
    private final Ignores ignores;
    private final Map<UUID, Arrival> arriving = new ConcurrentHashMap<>();
    /** Moved over at the join, so the quit of a session this login replaces cannot take the new arrival with it. */
    private final Map<UUID, Arrival> arrived = new ConcurrentHashMap<>();

    public Arrivals(Plugin plugin, ArrivalRepository repository, int startingCoins, Messages messages, VanishedPlayers vanished,
                    PlayerSettings settings, Xp xp, Ignores ignores) {
        this.plugin = plugin;
        this.repository = repository;
        this.startingCoins = startingCoins;
        this.messages = messages;
        this.vanished = vanished;
        this.settings = settings;
        this.xp = xp;
        this.ignores = ignores;
    }

    public Optional<Arrival> of(Player player) {
        return Optional.ofNullable(arrived.get(player.getUniqueId()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        var uuid = event.getUniqueId();
        try {
            var arrival = repository.arrive(uuid, event.getName(), startingCoins);
            arriving.put(uuid, arrival);
            vanished.set(uuid, arrival.vanished());
        } catch (RuntimeException e) {
            plugin.getSLF4JLogger().error("Could not read what {} arrives with, turning the login away", event.getName(), e);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, messages.bilingual("login.retry", Component.newline()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLoginResult(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            arriving.remove(event.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        var arrival = arriving.remove(player.getUniqueId());
        if (arrival != null) {
            arrived.put(player.getUniqueId(), arrival);
            settings.loaded(player, arrival.settings());
            xp.loaded(player, arrival.xp());
            ignores.loaded(player, arrival.ignored());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        arrived.remove(event.getPlayer().getUniqueId());
    }
}
