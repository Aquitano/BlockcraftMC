package me.blockcraft.lobby.listener;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.text.Component;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

public final class LocalizedSigns implements Listener {

    private final Plugin plugin;
    private final List<BiFunction<Sign, Language, Optional<List<Component>>>> renderers;
    private final HashSet<Location> recognized = new HashSet<>();

    public LocalizedSigns(Plugin plugin, List<BiFunction<Sign, Language, Optional<List<Component>>>> renderers) {
        this.plugin = plugin;
        this.renderers = List.copyOf(renderers);
    }

    @EventHandler
    public void onChunkSent(PlayerChunkLoadEvent event) {
        var chunk = event.getChunk();
        Tasks.sync(plugin, () -> {
            var player = event.getPlayer();
            if (player.isOnline() && player.getWorld().equals(chunk.getWorld()) && player.isChunkSent(chunk.getChunkKey())
                    && chunk.isLoaded()) {
                for (var state : chunk.getTileEntities()) {
                    if (state instanceof Sign sign && send(player, sign)) {
                        recognized.add(sign.getLocation());
                    }
                }
            }
        });
    }

    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onLanguageChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.LANGUAGE) {
            refresh(event.getPlayer());
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        Tasks.sync(plugin, () -> refresh(event.getPlayer()));
    }

    public void changed(Location location) {
        recognized.add(location);
        Tasks.sync(plugin, () -> location.getWorld().getPlayers().forEach(player -> show(player, location)));
    }

    private void refresh(Player player) {
        if (player.isOnline()) {
            recognized.forEach(location -> show(player, location));
        }
    }

    private void show(Player player, Location location) {
        if (player.getWorld().equals(location.getWorld()) && location.isChunkLoaded()
                && player.isChunkSent(Chunk.getChunkKey(location)) && location.getBlock().getState() instanceof Sign sign) {
            send(player, sign);
        }
    }

    private boolean send(Player player, Sign sign) {
        var language = PaperLanguage.of(player);
        for (var renderer : renderers) {
            var rendered = renderer.apply(sign, language);
            if (rendered.isEmpty()) continue;
            var lines = rendered.orElseThrow();
            for (int index = 0; index < 4; index++) {
                sign.getSide(Side.FRONT).line(index, index < lines.size() ? lines.get(index) : Component.empty());
            }
            player.sendBlockUpdate(sign.getLocation(), sign);
            return true;
        }
        return false;
    }
}
