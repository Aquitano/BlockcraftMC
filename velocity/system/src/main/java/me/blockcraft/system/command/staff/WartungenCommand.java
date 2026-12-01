package me.blockcraft.system.command.staff;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import me.blockcraft.system.ProxySettings;
import me.blockcraft.system.SystemPermissions;
import me.blockcraft.system.command.CommandSupport;

import java.util.ArrayList;
import java.util.List;

/**
 * Maintenance mode: announced over a minute (or immediately with "now"), toggled off by running it again.
 * Running it during the announcement cancels the pending switch instead.
 */
public final class WartungenCommand {

    private final Object plugin;
    private final CommandSupport support;
    private final ProxyServer proxy;
    private final ProxySettings settings;
    private final List<ScheduledTask> pending = new ArrayList<>();

    public WartungenCommand(Object plugin, CommandSupport support, ProxyServer proxy, ProxySettings settings) {
        this.plugin = plugin;
        this.support = support;
        this.proxy = proxy;
        this.settings = settings;
    }

    public BrigadierCommand create() {
        return new BrigadierCommand(BrigadierCommand.literalArgumentBuilder("wartungen")
                .requires(CommandSupport.permission(SystemPermissions.MAINTENANCE))
                .executes(support.run((source, context) -> toggle(false)))
                .then(BrigadierCommand.literalArgumentBuilder("now")
                        .executes(support.run((source, context) -> toggle(true)))));
    }

    private synchronized void toggle(boolean now) {
        if (settings.maintenance()) {
            settings.setMaintenance(false);
            support.broadcast(proxy, messages -> messages.get("wartungen.disabled"));
            return;
        }
        if (now) {
            enable("wartungen.enabled-now");
            return;
        }
        if (!pending.isEmpty()) {
            cancelPending();
            support.broadcast(proxy, messages -> messages.get("wartungen.cancelled"));
            return;
        }
        pending.addAll(MinuteCountdown.start(plugin, proxy, support, "wartungen", () -> enable("wartungen.enabled")));
    }

    private synchronized void cancelPending() {
        pending.forEach(ScheduledTask::cancel);
        pending.clear();
    }

    private synchronized void enable(String announcement) {
        cancelPending();
        settings.setMaintenance(true);
        support.broadcast(proxy, messages -> messages.get(announcement));
        for (Player player : proxy.getAllPlayers()) {
            if (!player.hasPermission(SystemPermissions.MAINTENANCE_JOIN)) {
                player.disconnect(support.messages(player).getJoined("wartungen.kick-screen"));
            }
        }
    }
}
