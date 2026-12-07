package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.message.Language;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.network.ServerDirectory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Keeps every player's tab header and footer (player count as they may see it, current server, links) current.
 * The ticking refresh is what keeps the count honest: a player hopping servers changes what others may see.
 */
public final class TabHeaderListener implements Runnable {

    private record Rendered(Component header, Component footer) {}
    private record Inputs(int visible, int max, String group, Language language) {}
    private final Map<UUID, Inputs> sent = new HashMap<>();
    private final Map<Inputs, Rendered> rendered = new HashMap<>();
    private final ProxyServer proxy;
    private final PlayerVisibility visibility;
    private final SystemConfig config;
    private final Messages messages;
    private final PlayerChoices choices;
    private final ServerDirectory directory;

    public TabHeaderListener(ProxyServer proxy, PlayerVisibility visibility, SystemConfig config, Messages messages, PlayerChoices choices,
                             ServerDirectory directory) {
        this.proxy = proxy;
        this.directory = directory;
        this.visibility = visibility;
        this.config = config;
        this.messages = messages;
        this.choices = choices;
    }

    @Subscribe
    public synchronized void onServerPostConnect(ServerPostConnectEvent event) {
        sent.remove(event.getPlayer().getUniqueId());
        refreshAll();
    }

    @Subscribe
    public synchronized void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            refreshExcept(Set.of(event.getPlayer().getUniqueId()));
        }
    }

    @Override
    public void run() {
        refreshAll();
    }

    public synchronized void refreshAll() {
        refreshExcept(Set.of());
    }

    private void refreshExcept(Set<UUID> excluded) {
        var players = proxy.getAllPlayers().stream().filter(player -> player.isActive() && !excluded.contains(player.getUniqueId())).toList();
        sent.keySet().retainAll(players.stream().map(Player::getUniqueId).collect(Collectors.toSet()));
        int publicCount = visibility.publicCount(players);
        var active = new HashSet<Inputs>();
        for (Player player : players) {
            int visible = player.hasPermission(SystemPermissions.SEE_VANISHED) ? players.size()
                    : publicCount + (visibility.isVanished(player) ? 1 : 0);
            var server = CommandSupport.currentServer(player);
            var inputs = new Inputs(visible, config.maxPlayers(), directory.groupOf(server).orElse(server),
                    choices.language(player));
            active.add(inputs);
            if (!inputs.equals(sent.get(player.getUniqueId()))) {
                var next = rendered.computeIfAbsent(inputs, this::render);
                player.sendPlayerListHeaderAndFooter(next.header(), next.footer());
                sent.put(player.getUniqueId(), inputs);
            }
        }
        rendered.keySet().retainAll(active);
    }

    private Rendered render(Inputs inputs) {
        var online = Formatter.number("online", inputs.visible());
        var max = Formatter.number("max", inputs.max());
        var localized = messages.forLanguage(inputs.language());
        return new Rendered(localized.getJoined("tab.header", max, online),
                localized.getJoined("tab.footer", max, online, Placeholder.component("server", LobbyConnector.title(inputs.group(), localized))));
    }
}
