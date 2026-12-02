package me.blockcraft.lobby.listener;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.rank.Ranks;
import me.blockcraft.api.scoreboard.Sidebar;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * The sidebar is the player's card: rank, coins and network level, plus where to find us. The experience bar
 * shows the progress towards the next level.
 */
public final class LobbyHud implements Listener {

    private final Plugin plugin;
    private final Messages messages;
    private final Sidebar sidebar;
    private final Map<UUID, Integer> shownCoins = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    /** Whose balance is being read. A refresh asked for meanwhile reads once more afterwards, so an older read never lands last. */
    private final Set<UUID> reading = new HashSet<>();
    private final Set<UUID> readAgain = new HashSet<>();

    public LobbyHud(Plugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
        this.sidebar = new Sidebar(messages.get("sidebar.title"));
    }

    /** Redraws every {@code redrawTicks} from what is shown, and reads every balance again every {@code balanceTicks}. */
    public void start(Database database, long redrawTicks, long balanceTicks) {
        database.listen("vcoins", account -> Tasks.sync(plugin, () -> {
            var player = Bukkit.getPlayer(UUID.fromString(account));
            if (player != null) {
                refresh(List.of(player));
            }
        }), () -> Tasks.sync(plugin, this::refreshAll));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::redrawAll, redrawTicks, redrawTicks));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, balanceTicks, balanceTicks));
    }

    public void stop() {
        tasks.forEach(BukkitTask::cancel);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(List.of(event.getPlayer()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        shownCoins.remove(event.getPlayer().getUniqueId());
    }

    /** The balance the sidebar shows; empty until the read at the join came back. */
    public OptionalInt coins(Player player) {
        var coins = shownCoins.get(player.getUniqueId());
        return coins == null ? OptionalInt.empty() : OptionalInt.of(coins);
    }

    /** The proxy's word on the pack arrives after the join, and the icons depend on it. */
    @EventHandler
    public void onResourcePack(PlayerResourcePackStatusEvent event) {
        var player = event.getPlayer();
        coins(player).ifPresentOrElse(coins -> show(player, coins), () -> refresh(List.of(player)));
    }

    private void redrawAll() {
        for (var player : Bukkit.getOnlinePlayers()) {
            var coins = shownCoins.get(player.getUniqueId());
            if (coins != null) {
                show(player, coins);
            }
        }
    }

    private void refreshAll() {
        refresh(List.copyOf(Bukkit.getOnlinePlayers()));
    }

    /** At most one read per player at a time, so a slow database does not pile up reads. */
    private void refresh(List<Player> players) {
        var ids = new ArrayList<UUID>();
        for (var player : players) {
            var id = player.getUniqueId();
            if (reading.add(id)) {
                ids.add(id);
            } else {
                readAgain.add(id);
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        var coins = BlockcraftApi.get().coins();
        Tasks.async(plugin, () -> {
            try {
                return coins.balances(ids);
            } catch (DatabaseException e) {
                plugin.getSLF4JLogger().warn("Could not refresh lobby balances", e);
                return Map.<UUID, Integer>of();
            }
        }, balances -> read(ids, balances), () -> read(ids, Map.of()));
    }

    private void read(List<UUID> ids, Map<UUID, Integer> balances) {
        var again = new ArrayList<Player>();
        for (var id : ids) {
            reading.remove(id);
            boolean asked = readAgain.remove(id);
            var player = Bukkit.getPlayer(id);
            if (player == null) {
                continue;
            }
            var balance = balances.get(id);
            if (balance != null) {
                show(player, balance);
            }
            if (asked) {
                again.add(player);
            }
        }
        refresh(again);
    }

    private void show(Player player, int coins) {
        shownCoins.put(player.getUniqueId(), coins);
        var api = BlockcraftApi.get();
        var progress = api.xp().levels().progress(api.xp().total(player));
        player.setLevel(progress.level());
        player.setExp(Math.clamp(progress.into() / (float) progress.needed(), 0.0f, 1.0f));
        var localized = PaperLanguage.messages(messages, player);
        sidebar.show(player, localized.getLines("sidebar.lines",
                api.resourcePack().icons(player),
                Placeholder.component("rank",
                        Ranks.prefix(player).map(rank -> rank.shownTo(player)).orElse(localized.get("sidebar.no-rank"))),
                Formatter.number("coins", coins),
                Formatter.number("level", progress.level())));
    }
}
