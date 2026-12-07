package me.blockcraft.core.nick;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.player.ArrivalRepository.Arrival;
import me.blockcraft.common.settings.PlayerSetting;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Optional;

/**
 * Carries a nick from server to server, and wears or drops one by itself for players who asked for that. The stored
 * nick and settings arrive with the pre-login, so the join already decides: Paper lists a player for others only
 * after its join event, and a nick put on there is the only profile anyone receives. A nick applied first and taken
 * back a moment later would flicker for everyone watching the tab list.
 */
public final class NickListener implements Listener {

    private final Nicks nicks;
    private final Messages messages;

    public NickListener(Nicks nicks, Messages messages) {
        this.nicks = nicks;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        var api = BlockcraftApi.get();
        boolean auto = api.settings().enabled(player, PlayerSetting.AUTO_NICK);
        if (auto && api.isLobby() && !api.settings().enabled(player, PlayerSetting.KEEP_NICK)) {
            nicks.dropStored(player, () -> player.sendMessage(PaperLanguage.messages(messages, player).get("nick.auto-off")));
            return;
        }
        api.arrivals().of(player).flatMap(Arrival::nick).ifPresentOrElse(nick -> {
            nicks.wear(player, nick);
            if (event.joinMessage() != null) {
                event.joinMessage(Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW, player.teamDisplayName()));
            }
            player.sendMessage(PaperLanguage.messages(messages, player).get("nick.still-active", Nicks.shown(player, nick)));
        }, () -> {
            if (auto && !api.isLobby()) {
                nickForTheRound(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        nicks.forget(event.getPlayer());
    }

    private void nickForTheRound(Player player) {
        nicks.assign(player, Optional.empty(), nick -> nick.ifPresent(worn ->
                player.sendMessage(PaperLanguage.messages(messages, player).get("nick.auto", Nicks.shown(player, worn)))));
    }
}
