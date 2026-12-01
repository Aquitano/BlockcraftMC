package me.blockcraft.api.audit;

import me.blockcraft.api.player.RealNames;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.task.Tasks;
import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.StaffActionRepository;
import me.blockcraft.common.player.PlayerReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The staff audit log: every call writes one row to {@code bc_staff_actions} off the main thread, and the actions
 * named in {@code audit.notify} also reach every online player holding {@code audit.notify-permission}. An action is
 * a short key such as {@code gamemode.creative} or {@code invsee.edit}; names are the real account names.
 */
public final class StaffAudit {

    private static final PlayerReference CONSOLE = PlayerReference.named("Console");

    public record Notices(Set<String> actions, String permission) {

        public static Notices from(StrictConfig section) {
            return new Notices(Set.copyOf(section.texts("notify")), section.text("notify-permission"));
        }
    }

    private final Plugin plugin;
    private final StaffActionRepository repository;
    private final RealNames realNames;
    private final String server;
    private final Notices notices;
    private final Messages messages;

    public StaffAudit(Plugin plugin, StaffActionRepository repository, RealNames realNames, String server, Notices notices,
                      Messages messages) {
        this.plugin = plugin;
        this.repository = repository;
        this.realNames = realNames;
        this.server = server;
        this.notices = notices;
        this.messages = messages;
    }

    public void record(CommandSender issuer, String action) {
        record(issuer, action, Optional.empty(), Optional.empty());
    }

    public void record(CommandSender issuer, String action, String detail) {
        record(issuer, action, Optional.empty(), Optional.of(detail));
    }

    public void record(CommandSender issuer, String action, Player target) {
        record(issuer, action, Optional.of(target), Optional.empty());
    }

    public void record(CommandSender issuer, String action, Player target, String detail) {
        record(issuer, action, Optional.of(target), Optional.of(detail));
    }

    /** For a target who may be offline, such as an account whose coins were changed by name. */
    public void record(CommandSender issuer, String action, PlayerReference target, String detail) {
        record(issuer, action, Optional.of(target), Optional.empty(), Optional.of(detail));
    }

    private void record(CommandSender issuer, String action, Optional<Player> target, Optional<String> detail) {
        record(issuer, action, target.map(this::reference), target, detail);
    }

    private void record(CommandSender issuer, String action, Optional<PlayerReference> targetReference,
                        Optional<Player> target, Optional<String> detail) {
        var issuerReference = reference(issuer);
        Tasks.async(plugin, () -> repository.record(issuerReference, action, targetReference, detail, server));
        if (notices.actions().contains(action)) {
            var about = targetReference.or(() -> Optional.of(issuerReference).filter(reference -> reference.uuid().isPresent()));
            var german = notice(messages, issuerReference, action, targetReference, detail, about);
            var english = notice(messages.forLanguage(Language.ENGLISH), issuerReference, action, targetReference, detail, about);
            notifyStaff(issuer, target, german.equals(english) ? german : german.append(Component.newline()).append(english));
        }
    }

    private Component notice(Messages messages, PlayerReference issuer, String action, Optional<PlayerReference> target,
                             Optional<String> detail, Optional<PlayerReference> about) {
        return messages.get("audit.notice",
                Placeholder.unparsed("issuer", issuer.name()),
                Placeholder.component("action", label(messages, action)),
                Placeholder.component("target", target
                        .map(reference -> messages.get("audit.notice-target", Placeholder.unparsed("target", reference.name())))
                        .orElseGet(Component::empty)),
                Placeholder.component("detail", detail
                        .map(text -> messages.get("audit.notice-detail", Placeholder.unparsed("detail", text)))
                        .orElseGet(Component::empty)),
                Placeholder.unparsed("server", server))
                .append(about.map(reference -> buttons(messages, reference.name())).orElseGet(Component::empty));
    }

    private static Component label(Messages messages, String action) {
        String key = "audit.labels." + action;
        return messages.has(key) ? messages.get(key) : Component.text(action);
    }

    private static Component buttons(Messages messages, String player) {
        return button(messages, "goto", player).append(button(messages, "whois", player));
    }

    private static Component button(Messages messages, String command, String player) {
        return Component.space().append(messages.get("audit.buttons." + command)
                .clickEvent(ClickEvent.runCommand("/" + command + " " + player))
                .hoverEvent(HoverEvent.showText(
                        messages.get("audit.buttons." + command + "-hover", Placeholder.unparsed("player", player)))));
    }

    private PlayerReference reference(CommandSender sender) {
        return sender instanceof Player player ? reference(player) : CONSOLE;
    }

    private PlayerReference reference(Player player) {
        return PlayerReference.known(player.getUniqueId(), realNames.of(player));
    }

    /** A plugin message needs a connection to travel on, so the console's notices ride on whoever is online. */
    private void notifyStaff(CommandSender issuer, Optional<Player> target, Component notice) {
        Stream.concat(Stream.of(issuer).filter(Player.class::isInstance).map(Player.class::cast),
                        Stream.concat(target.stream().filter(Player::isOnline), Bukkit.getOnlinePlayers().stream()))
                .findFirst()
                .ifPresent(carrier -> ProxyMessaging.notifyStaff(plugin, carrier, notices.permission(), notice));
    }
}
