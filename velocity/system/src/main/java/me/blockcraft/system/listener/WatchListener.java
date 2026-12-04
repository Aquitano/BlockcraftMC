package me.blockcraft.system.listener;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.common.moderation.WatchRepository;
import me.blockcraft.system.StaffButtons;
import me.blockcraft.system.StaffButtons.Button;
import me.blockcraft.system.SystemPermissions;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.slf4j.Logger;

import java.time.Duration;

/**
 * Tells the team when a player with open reports or a punishment from the last {@code watch.recent-days} logs in, and
 * whoever may run {@code /alts} when the player shares an address with a banned account.
 */
public final class WatchListener {

    private final Object plugin;
    private final ProxyServer proxy;
    private final WatchRepository watches;
    private final Duration recent;
    private final Duration addressRetention;
    private final CommandSupport support;
    private final StaffButtons buttons;
    private final Logger logger;

    public WatchListener(Object plugin, ProxyServer proxy, WatchRepository watches, Duration recent, Duration addressRetention, CommandSupport support,
                         StaffButtons buttons, Logger logger) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.watches = watches;
        this.recent = recent;
        this.addressRetention = addressRetention;
        this.support = support;
        this.buttons = buttons;
        this.logger = logger;
    }

    /** The login does not wait for it. */
    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        proxy.getScheduler().buildTask(plugin, () -> {
            try {
                var watch = watches.of(player.getUniqueId(), player.getUsername(), recent, addressRetention);
                if (watch.hasRecord()) {
                    alert(player, watch);
                }
                if (watch.bannedAlts() > 0) {
                    alertBannedAlts(player, watch.bannedAlts());
                }
            } catch (DatabaseException e) {
                logger.warn("Could not look up reports and punishments of {}", player.getUsername(), e);
            }
        }).schedule();
    }

    private void alert(Player player, WatchRepository.Watch watch) {
        for (Player staff : proxy.getAllPlayers()) {
            if (staff.hasPermission(SystemPermissions.TEAM)) {
                var notice = support.messages(staff).get("watch.joined", Placeholder.unparsed("player", player.getUsername()),
                                Formatter.number("reports", watch.openReports()),
                                Formatter.number("punishments", watch.recentPunishments()),
                                Formatter.number("days", recent.toDays()));
                staff.sendMessage(notice.append(buttons.of(staff, player.getUsername(), Button.GOTO, Button.WHOIS)));
            }
        }
    }

    private void alertBannedAlts(Player player, int bannedAlts) {
        for (Player staff : proxy.getAllPlayers()) {
            if (staff.hasPermission(SystemPermissions.ALTS)) {
                var notice = support.messages(staff).get("watch.banned-alts", Placeholder.unparsed("player", player.getUsername()),
                                Formatter.number("count", bannedAlts));
                staff.sendMessage(notice.append(buttons.of(staff, player.getUsername(), Button.GOTO, Button.WHOIS, Button.ALTS)));
            }
        }
    }
}
