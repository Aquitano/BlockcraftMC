package me.blockcraft.system.command.player;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.network.ServerDirectory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Invites the whole network to the sender's server; limited per day unless the player may skip the delay. */
public final class JoinMeCommand {

    private final CommandSupport support;
    private final ProxyServer proxy;
    private final PlayerVisibility visibility;
    private final IgnoreList ignores;
    private final SystemConfig config;
    private final ServerDirectory directory;
    private final Messages messages;
    private final Map<UUID, Integer> usesToday = new ConcurrentHashMap<>();
    private final Map<String, UUID> announcers = new ConcurrentHashMap<>();

    public JoinMeCommand(CommandSupport support, ProxyServer proxy, PlayerVisibility visibility, IgnoreList ignores,
                         SystemConfig config, ServerDirectory directory, Messages messages) {
        this.support = support;
        this.proxy = proxy;
        this.visibility = visibility;
        this.ignores = ignores;
        this.config = config;
        this.directory = directory;
        this.messages = messages;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("joinme")
                .requires(CommandSupport.permission(SystemPermissions.JOIN_ME))
                .executes(support.asPlayer((player, context) -> announce(player)))
                .then(BrigadierCommand.literalArgumentBuilder("clear")
                        .requires(CommandSupport.permission(SystemPermissions.JOIN_ME_CLEAR))
                        .executes(support.run((source, context) -> {
                            resetDailyUses();
                            source.sendMessage(support.messages(source).get("joinme.cleared"));
                        }))));
    }

    public void resetDailyUses() {
        usesToday.clear();
    }

    /** A JoinMe stays live while the player who sent it is still on that server. */
    public boolean isLive(String server) {
        return Optional.ofNullable(announcers.get(server)).flatMap(proxy::getPlayer)
                .filter(announcer -> server.equals(CommandSupport.currentServer(announcer))).isPresent();
    }

    private void announce(Player player) {
        if (!player.hasPermission(SystemPermissions.JOIN_ME_NO_DELAY)) {
            int used = usesToday.merge(player.getUniqueId(), 1, Integer::sum);
            if (used > config.joinMe().dailyLimit()) {
                player.sendMessage(support.messages(player).get("joinme.limit"));
                return;
            }
        }
        String server = CommandSupport.currentServer(player);
        announcers.put(server, player.getUniqueId());
        for (Player viewer : proxy.getAllPlayers()) {
            if (!ignores.ignores(viewer, player)) {
                announceTo(player, viewer, server);
            }
        }
    }

    private void announceTo(Player player, Player viewer, String server) {
        var messages = support.messages(viewer);
        var frame = messages.get("joinme.frame");
        var blank = Component.space();
        var lines = List.of(
                frame,
                blank,
                messages.get("joinme.game." + gameKey(server), Placeholder.unparsed("player", visibility.shownName(player))),
                blank,
                messages.get("joinme.click")
                        .clickEvent(ClickEvent.runCommand("/serverjoin " + server))
                        .hoverEvent(HoverEvent.showText(messages.get("joinme.click-hover"))),
                blank,
                frame);
        lines.forEach(viewer::sendMessage);
    }

    /** messages.yml names games by their group: {@code joinme.game.<group>}. */
    private String gameKey(String server) {
        return directory.groupOf(server).filter(group -> messages.has("joinme.game." + group)).orElse("default");
    }
}
