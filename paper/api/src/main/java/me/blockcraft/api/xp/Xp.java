package me.blockcraft.api.xp;

import me.blockcraft.api.notification.Notifications;
import me.blockcraft.api.task.DurableWrites;
import me.blockcraft.api.task.SerialTasks;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.xp.XpRepository;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Network XP and levels. Totals are cached per online player so chat and menus can show the level without a
 * query; awards go to the database first and the cache follows, so a level-up is judged on the stored total.
 * Awards to one player run in order, because the stored total after one must not already include the next.
 */
public final class Xp implements Listener {

    private final Plugin plugin;
    private final XpRepository repository;
    private final Levels levels;
    private final Map<XpReward, Integer> rewards;
    private final Notifications notifications;
    private final Map<UUID, Object> sessions = new java.util.HashMap<>();
    private final Map<UUID, Long> totals = new ConcurrentHashMap<>();
    private final SerialTasks<UUID> awards;
    private final DurableWrites writes;

    public Xp(Plugin plugin, XpRepository repository, Levels levels, Map<XpReward, Integer> rewards,
              Notifications notifications, DurableWrites writes) {
        this.plugin = plugin;
        this.repository = repository;
        this.levels = levels;
        this.rewards = rewards;
        this.notifications = notifications;
        this.awards = new SerialTasks<>(plugin);
        this.writes = writes;
    }

    public Levels levels() {
        return levels;
    }

    /** The cached total: what the player arrived with plus every award since. */
    public long total(Player player) {
        return totals.getOrDefault(player.getUniqueId(), 0L);
    }

    public int level(Player player) {
        return levels.levelFor(total(player));
    }

    /** Returns what the reward is worth, so a round summary can name the XP it handed out. */
    public int award(Player player, XpReward reward) {
        int amount = rewards.getOrDefault(reward, 0);
        award(player, amount);
        return amount;
    }

    /** For a player who is not online, so nothing is cached or shown; their next join loads the new total. */
    public int award(UUID uuid, XpReward reward) {
        int amount = rewards.getOrDefault(reward, 0);
        if (amount > 0) {
            awards.submit(uuid, writes.retrying(() -> repository.add(uuid, amount)), total -> { }, () -> { });
        }
        return amount;
    }

    /** The same reward for every one of the players, stored in one statement; returns what it is worth to each. */
    public int award(Collection<? extends Player> players, XpReward reward) {
        int amount = rewards.getOrDefault(reward, 0);
        if (amount <= 0 || players.isEmpty()) {
            return amount;
        }
        var started = new HashMap<Player, Object>();
        players.forEach(player -> started.put(player, sessions.get(player.getUniqueId())));
        var ids = players.stream().map(Player::getUniqueId).distinct().toList();
        awards.submit(ids, writes.retrying(() -> repository.add(ids, amount)),
                stored -> started.forEach((player, session) -> awarded(player, session, amount, stored.get(player.getUniqueId()))),
                () -> { });
        return amount;
    }

    public void award(Player player, int amount) {
        if (amount <= 0) {
            return;
        }
        var uuid = player.getUniqueId();
        var session = sessions.get(uuid);
        awards.submit(uuid, writes.retrying(() -> repository.add(uuid, amount)), total -> awarded(player, session, amount, total), () -> { });
    }

    private void awarded(Player player, Object session, int amount, long total) {
        var uuid = player.getUniqueId();
        var online = plugin.getServer().getPlayer(uuid);
        if (online == null || !sessions.containsKey(uuid)) {
            return;
        }
        long cached = totals.merge(uuid, total, Math::max);
        int before = levels.levelFor(total - amount);
        int after = levels.levelFor(total);
        if (online == player && sessions.get(uuid) == session) {
            notifications.xp(player, amount, after > before ? levels.levelFor(cached) : 0);
        }
        if (after > before) {
            plugin.getServer().getPluginManager().callEvent(new LevelUpEvent(online, levels.levelFor(cached)));
        }
    }

    /** The total {@link me.blockcraft.api.player.Arrivals} read, cached as the player joins. */
    public void loaded(Player player, long total) {
        var uuid = player.getUniqueId();
        var session = new Object();
        sessions.put(uuid, session);
        totals.put(uuid, total);
        Tasks.later(plugin, 1L, () -> {
            if (sessions.get(uuid) == session) {
                plugin.getServer().getPluginManager().callEvent(new XpLoadedEvent(player));
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
        totals.remove(event.getPlayer().getUniqueId());
    }
}
