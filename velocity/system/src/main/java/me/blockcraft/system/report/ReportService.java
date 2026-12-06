package me.blockcraft.system.report;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.operation.NetworkRequest;
import me.blockcraft.common.network.operation.OperationResult;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.common.report.ReportRepository;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerLookup;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemPermissions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.slf4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores a report against the account behind the name the reporter sees, so a nick cannot be reported as a
 * player of its own and a vanished staff member cannot be found by name, then tells the staff who listen.
 */
public final class ReportService {

    private final ProxyServer proxy;
    private final Logger logger;
    private final ReportRepository reports;
    private final NotifyPreferences preferences;
    private final Messages messages;
    private final PlayerChoices choices;
    private final Duration cooldown;
    private final Map<UUID, Instant> lastReport = new ConcurrentHashMap<>();

    private final PlayerLookup lookup;
    private final PlayerVisibility visibility;

    public ReportService(ProxyServer proxy, Logger logger, ReportRepository reports,
                         NotifyPreferences preferences, Messages messages, Duration cooldown,
                         PlayerLookup lookup, PlayerVisibility visibility, PlayerChoices choices) {
        this.proxy = proxy;
        this.logger = logger;
        this.reports = reports;
        this.preferences = preferences;
        this.messages = messages;
        this.choices = choices;
        this.cooldown = cooldown;
        this.lookup = lookup;
        this.visibility = visibility;
    }

    public OperationResult submit(Player reporter, String targetName, String reason) {
        if (!PlayerReference.isName(targetName)) {
            reporter.sendMessage(choices.messages(messages, reporter).get("report.invalid-player"));
            return OperationResult.REJECTED;
        }
        if (!NetworkRequest.isText(reason)) {
            reporter.sendMessage(choices.messages(messages, reporter).get("report.reason-too-long", Formatter.number("max", NetworkRequest.MAX_TEXT_LENGTH)));
            return OperationResult.REJECTED;
        }
        var found = lookup.findVisible(reporter, targetName, choices.messages(messages, reporter).get("report.unknown-player"));
        if (found.isEmpty()) {
            return OperationResult.REJECTED;
        }
        var account = found.get();
        var target = account.online();
        String reported = account.name();
        String shown = target.map(player -> visibility.nameFor(reporter, player)).orElse(reported);
        if (reported.equalsIgnoreCase(reporter.getUsername())) {
            reporter.sendMessage(choices.messages(messages, reporter).get("report.self"));
            return OperationResult.REJECTED;
        }
        var now = Instant.now();
        var secondsLeft = reserveCooldown(reporter.getUniqueId(), now);
        if (secondsLeft.isPresent()) {
            reporter.sendMessage(choices.messages(messages, reporter).get("report.cooldown", Formatter.number("seconds", secondsLeft.getAsLong()),
                    Formatter.choice("unit", secondsLeft.getAsLong())));
            return OperationResult.REJECTED;
        }
        var server = target.flatMap(Player::getCurrentServer).map(ServerConnection::getServerInfo).map(ServerInfo::getName);
        int count;
        try {
            if (!reports.insert(PlayerReference.known(reporter.getUniqueId(), reporter.getUsername()),
                    PlayerReference.known(account.uuid(), account.name()), reason, server.orElseGet(() -> messages.raw("report.offline-server")))) {
                lastReport.remove(reporter.getUniqueId(), now);
                reporter.sendMessage(choices.messages(messages, reporter).get("report.exists"));
                return OperationResult.REJECTED;
            }
            count = reports.countByReported(account.uuid(), account.name());
        } catch (DatabaseException exception) {
            lastReport.remove(reporter.getUniqueId(), now);
            logger.error("Report of {} by {} failed", reported, reporter.getUsername(), exception);
            reporter.sendMessage(choices.messages(messages, reporter).get("report.error"));
            return OperationResult.FAILED;
        }
        notifyStaff(reporter, reported, reason, server, count);
        reporter.sendMessage(choices.messages(messages, reporter).get("report.success", Placeholder.unparsed("player", shown)));
        return OperationResult.APPLIED;
    }

    /**
     * Takes the reporter's cooldown from {@code now} unless an earlier report still holds it, in which case the seconds
     * left come back. Only this is locked, so two reports at once cannot both pass while the database work runs freely.
     */
    private OptionalLong reserveCooldown(UUID reporter, Instant now) {
        synchronized (lastReport) {
            lastReport.values().removeIf(at -> !at.plus(cooldown).isAfter(now));
            var last = lastReport.get(reporter);
            long secondsLeft = last == null ? 0 : Duration.between(now, last.plus(cooldown)).toSeconds();
            if (secondsLeft > 0) {
                return OptionalLong.of(secondsLeft);
            }
            lastReport.put(reporter, now);
            return OptionalLong.empty();
        }
    }

    public OperationResult claim(Player staff, int reportId) {
        if (!staff.hasPermission("blockcraft.reports.menu")) {
            staff.sendMessage(choices.messages(messages, staff).get("no-permission"));
            return OperationResult.REJECTED;
        }
        var report = reports.byId(reportId);
        if (report.isEmpty()) {
            staff.sendMessage(choices.messages(messages, staff).get("report.claim.closed", Formatter.number("id", reportId)));
            return OperationResult.REJECTED;
        }
        if (!reports.claim(reportId, staff.getUniqueId(), staff.getUsername())) {
            staff.sendMessage(choices.messages(messages, staff).get("report.claim.unavailable", Formatter.number("id", reportId)));
            return OperationResult.REJECTED;
        }
        var claimed = report.get();
        var reporter = claimed.reporterId().isPresent()
                ? proxy.getPlayer(claimed.reporterId().get())
                : proxy.getPlayer(claimed.reporter());
        reporter.ifPresent(player -> player.sendMessage(choices.messages(messages, player).get("report.claimed", Formatter.number("id", reportId))));
        staff.sendMessage(choices.messages(messages, staff).get("report.claim.taken", Formatter.number("id", reportId)));
        return OperationResult.APPLIED;
    }

    private void notifyStaff(Player reporter, String reported, String reason, Optional<String> server, int count) {
        var details = TagResolver.resolver(
                Placeholder.unparsed("reporter", reporter.getUsername()),
                Placeholder.unparsed("reported", reported),
                Placeholder.unparsed("reason", reason),
                Formatter.number("count", count));
        for (Player staff : proxy.getAllPlayers()) {
            if (!staff.hasPermission(SystemPermissions.REPORT_NOTIFY) || !preferences.enabled(staff)) {
                continue;
            }
            var localized = choices.messages(messages, staff);
            var location = Placeholder.unparsed("server", server.orElseGet(() -> localized.raw("report.offline-server")));
            notice(localized, TagResolver.resolver(details, location), count, server.isPresent() && staff.hasPermission(SystemPermissions.GOTO))
                    .forEach(staff::sendMessage);
        }
    }

    /**
     * The reported name is the whole notice: it carries the details on hover and, for a viewer who may /goto, jumps to
     * the player on click.
     */
    private List<Component> notice(Messages messages, TagResolver details, int count, boolean jumpable) {
        var hover = new ArrayList<>(messages.getLines("report.staff.hover", details));
        var target = messages.get("report.staff.target", details);
        if (jumpable) {
            hover.addAll(messages.getLines("report.staff.hover-goto", details));
            target = target.clickEvent(ClickEvent.runCommand(PlainTextComponentSerializer.plainText()
                    .serialize(messages.get("report.staff.goto-command", details))));
        }
        target = target.hoverEvent(HoverEvent.showText(Component.join(JoinConfiguration.newlines(), hover)));
        var lines = new ArrayList<Component>();
        lines.add(messages.get("report.staff.notice", TagResolver.resolver(Placeholder.component("target", target), details)));
        lines.add(messages.get("report.staff.reason", details));
        if (count > 1) {
            lines.add(messages.get("report.staff.count", details));
        }
        return lines;
    }
}
