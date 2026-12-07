package me.blockcraft.signs.sign;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import me.blockcraft.api.network.ServerGroups;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.network.GroupStatus;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Owns the registered signs and redraws them whenever the network's group status is refreshed. */
public final class StatusSigns implements Listener {

    private final Plugin plugin;
    private final SignStore store;
    private final ServerGroups groups;
    private final SignRenderer renderer;
    private final Map<Location, StatusSign> signs = new ConcurrentHashMap<>();
    private final Map<Location, GroupStatus> drawn = new ConcurrentHashMap<>();

    public StatusSigns(Plugin plugin, SignStore store, ServerGroups groups, SignRenderer renderer) {
        this.plugin = plugin;
        this.store = store;
        this.groups = groups;
        this.renderer = renderer;
    }

    public int load() {
        store.load().forEach(sign -> signs.put(sign.location(), sign));
        return signs.size();
    }

    public void add(StatusSign sign) {
        signs.put(sign.location(), sign);
        drawn.remove(sign.location());
        store.add(sign);
    }

    public void remove(Location location) {
        drawn.remove(location);
        if (signs.remove(location) != null) {
            store.remove(location);
        }
    }

    public Optional<StatusSign> find(Location location) {
        return Optional.ofNullable(signs.get(location)).filter(sign -> StatusSign.isSignType(location.getBlock().getType()));
    }

    public GroupStatus status(StatusSign sign) {
        return groups.status(sign.group());
    }

    /** Every group with a live server, for tab completion. */
    public Set<String> knownGroups() {
        return groups.known();
    }

    public void start() {
        groups.onRefresh(plugin, () -> signs.values().forEach(this::draw));
    }

    @EventHandler
    public void onChunkSent(PlayerChunkLoadEvent event) {
        var chunk = event.getChunk();
        Tasks.sync(plugin, () -> signs.values().stream()
                .filter(sign -> sign.location().getWorld().equals(chunk.getWorld()) && Chunk.getChunkKey(sign.location()) == chunk.getChunkKey())
                .forEach(sign -> renderer.show(event.getPlayer(), sign, status(sign))));
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        show(event.getPlayer());
    }

    @EventHandler
    public void onLanguageChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) {
            show(event.getPlayer());
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        Tasks.sync(plugin, () -> show(event.getPlayer()));
    }

    private void show(Player viewer) {
        signs.values().forEach(sign -> renderer.show(viewer, sign, status(sign)));
    }

    /** A drawn sign keeps its text while its chunk unloads, so only a changed status is drawn again. */
    private void draw(StatusSign sign) {
        var status = status(sign);
        if (status.equals(drawn.get(sign.location()))) return;
        if (renderer.render(sign, status)) {
            drawn.put(sign.location(), status);
            // Paper broadcasts the stored sign at the end of the tick that updated it.
            Tasks.sync(plugin, () -> {
                if (sign.equals(signs.get(sign.location()))) {
                    var current = status(sign);
                    sign.location().getWorld().getPlayers().forEach(viewer -> renderer.show(viewer, sign, current));
                }
            });
        }
    }
}
