package me.blockcraft.lobby.listener;

import me.blockcraft.api.config.Locations;
import me.blockcraft.api.player.Arrival;
import me.blockcraft.api.settings.PlayerSettingsLoadedEvent;
import me.blockcraft.api.settings.PlayerSettingChangedEvent;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.message.Messages;
import me.blockcraft.lobby.config.LobbyLocation;
import me.blockcraft.lobby.cosmetic.Pets;
import me.blockcraft.lobby.cosmetic.Trails;
import me.blockcraft.lobby.hider.PlayerHider;
import me.blockcraft.lobby.item.LobbyItems;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLocaleChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public final class JoinQuitListener implements Listener {

    private final Plugin plugin;
    private final Messages messages;
    private final Locations<LobbyLocation> locations;
    private final LobbyItems items;
    private final Trails trails;
    private final Pets pets;
    private final PlayerHider hider;

    public JoinQuitListener(Plugin plugin, Messages messages, Locations<LobbyLocation> locations,
                            LobbyItems items, Trails trails, Pets pets, PlayerHider hider) {
        this.plugin = plugin;
        this.messages = messages;
        this.locations = locations;
        this.items = items;
        this.trails = trails;
        this.pets = pets;
        this.hider = hider;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        event.joinMessage(null);
        player.setGameMode(GameMode.ADVENTURE);
        Arrival.show(player, messages.clientSelected("join.title", " / "));
        player.getInventory().setArmorContents(null);
        items.give(player, true);
        locations.get(LobbyLocation.SPAWN).ifPresent(player::teleport);
        player.setCollidable(false);
        hider.onJoin(player);
    }

    /** The hider choice is stored, so it is applied once the settings arrived rather than on join. */
    @EventHandler
    public void onSettingsLoaded(PlayerSettingsLoadedEvent event) {
        Player player = event.getPlayer();
        hider.applyStored(player);
        items.refreshLanguage(player, !hider.isHiding(player));
    }

    @EventHandler
    public void onSettingChanged(PlayerSettingChangedEvent event) {
        if (event.setting() == PlayerSetting.PLAYER_VISIBILITY) {
            var player = event.getPlayer();
            hider.applyStored(player);
            items.refreshHider(player, !hider.isHiding(player));
        } else if (event.setting() == PlayerSetting.LANGUAGE) {
            var player = event.getPlayer();
            items.refreshLanguage(player, !hider.isHiding(player));
        }
    }

    @EventHandler
    public void onLocaleChanged(PlayerLocaleChangeEvent event) {
        var player = event.getPlayer();
        Tasks.sync(plugin, () -> {
            if (player.isOnline()) items.refreshLanguage(player, !hider.isHiding(player));
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        event.quitMessage(null);
        trails.clear(player);
        hider.forget(player);
        pets.release(player.getUniqueId());
    }

}
