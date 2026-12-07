package me.blockcraft.system.moderation;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.DurationText;
import me.blockcraft.common.moderation.Punishment;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerLookup.Target;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemPermissions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Stream;

/** Applies punishments the way the old proxy did: store, kick the target if online, tell the staff. */
public final class PunishmentService {

    public record History(List<Punishment> entries, int bans, int mutes) {
    }

    private final ProxyServer proxy;
    private final PunishmentRepository punishments;
    private final Messages messages;
    private final PlayerChoices choices;
    private final PlayerVisibility visibility;

    public PunishmentService(ProxyServer proxy, PunishmentRepository punishments, Messages messages, PlayerChoices choices,
                             PlayerVisibility visibility) {
        this.proxy = proxy;
        this.punishments = punishments;
        this.messages = messages;
        this.choices = choices;
        this.visibility = visibility;
    }

    public Optional<Punishment> activeBan(Target target) {
        return punishments.activeBan(target.uuid());
    }

    public Optional<Punishment> activeBan(UUID player, Duration readLimit) {
        return punishments.activeBan(player, readLimit);
    }

    public Optional<Punishment> activeMute(Target target) {
        return punishments.activeMute(target.uuid());
    }

    /** Every ban and mute of one player in one list, newest first, next to the per-type counts. */
    public History history(Target target) {
        var bans = punishments.history(target.uuid(), PunishmentType.BAN);
        var mutes = punishments.history(target.uuid(), PunishmentType.MUTE);
        return new History(
                Stream.concat(bans.stream(), mutes.stream())
                        .sorted(Comparator.comparing(Punishment::createdAt).reversed())
                        .toList(),
                bans.size(), mutes.size());
    }

    public void ban(Target target, String reason, PlayerReference issuer, Optional<Duration> duration) {
        String publicName = visibility.publicName(target, target.name());
        punishments.ban(target.uuid(), reason, issuer, duration);
        announceBan(target, publicName);
    }

    public void mute(Target target, String reason, PlayerReference issuer, Optional<Duration> duration) {
        String publicName = visibility.publicName(target, target.name());
        punishments.mute(target.uuid(), reason, issuer, duration);
        announceMute(target, publicName);
    }

    /**
     * Stores the punishment in place of the active one of its type, for a /strafe over an earlier punishment.
     * {@code offlineName} is the name other players knew an offline target by, which staff who may not see real names
     * read.
     */
    public void replace(Target target, String offlineName, PunishmentType type, String reason, PlayerReference issuer,
                        Optional<Duration> duration) {
        String publicName = visibility.publicName(target, offlineName);
        punishments.replace(target.uuid(), type, reason, issuer, duration);
        switch (type) {
            case BAN -> announceBan(target, publicName);
            case MUTE -> announceMute(target, publicName);
        }
    }

    public void revoke(Target target, PunishmentType type, PlayerReference issuer) {
        punishments.revoke(target.uuid(), type, issuer);
        var placeholders = TagResolver.resolver(Placeholder.unparsed("player", target.name()), Placeholder.unparsed("issuer", issuer.name()));
        switch (type) {
            case BAN -> notify(SystemPermissions.KICK, "unban.notify", (staff, localized) -> placeholders);
            case MUTE -> notify(SystemPermissions.TEAM, "unmute.notify", (staff, localized) -> placeholders);
        }
    }

    public Component banScreen(Punishment ban) {
        String key = ban.isPermanent() ? "ban.screen-permanent" : "ban.screen-temporary";
        var german = screen(messages, key, ban);
        var english = screen(messages.forLanguage(Language.ENGLISH), key, ban);
        return german.equals(english) ? german : german.append(Component.newline()).append(Component.newline()).append(english);
    }

    private Component banScreen(Player player, Punishment ban) {
        return screen(choices.messages(messages, player), ban.isPermanent() ? "ban.screen-permanent" : "ban.screen-temporary", ban);
    }

    public Component muteScreen(Player player, Punishment mute) {
        return screen(choices.messages(messages, player), mute.isPermanent() ? "mute.screen-permanent" : "mute.screen-temporary", mute);
    }

    public static Component remaining(Messages messages, Punishment punishment) {
        return punishment.remaining()
                .map(left -> messages.get("duration.remaining", Placeholder.unparsed("time", new DurationText(messages).format(left))))
                .orElseGet(() -> messages.get("duration.permanent"));
    }

    public static TagResolver placeholders(Messages messages, String name, Punishment punishment) {
        return TagResolver.resolver(
                Placeholder.unparsed("player", name),
                Placeholder.unparsed("reason", punishment.reason()),
                Placeholder.unparsed("issuer", punishment.issuer().name()),
                Placeholder.component("remaining", remaining(messages, punishment)));
    }

    private void announceBan(Target target, String publicName) {
        punishments.activeBan(target.uuid()).ifPresent(ban -> {
            var online = proxy.getPlayer(target.uuid());
            String shown = wornNick(online).orElse(publicName);
            online.ifPresent(player -> player.disconnect(banScreen(player, ban)));
            notify(SystemPermissions.KICK, "ban.notify", (staff, localized) -> placeholders(localized, nameFor(staff, target, shown), ban));
        });
    }

    private void announceMute(Target target, String publicName) {
        punishments.activeMute(target.uuid()).ifPresent(mute -> {
            var online = proxy.getPlayer(target.uuid());
            String shown = wornNick(online).orElse(publicName);
            online.ifPresent(player -> player.sendMessage(muteScreen(player, mute)));
            notify(SystemPermissions.TEAM, "mute.notify", (staff, localized) -> placeholders(localized, nameFor(staff, target, shown), mute));
        });
    }

    /** Only a nick the live session wears replaces the name read at the start: a session without one may not have restored it yet. */
    private Optional<String> wornNick(Optional<Player> online) {
        return online.flatMap(visibility::nick).map(Nick::name);
    }

    private String nameFor(Player staff, Target target, String publicName) {
        return visibility.seesRealNames(staff) ? target.name() : publicName;
    }

    private static Component screen(Messages messages, String key, Punishment punishment) {
        return messages.getJoined(key, placeholders(messages, "", punishment));
    }

    private void notify(String permission, String key, BiFunction<Player, Messages, TagResolver> placeholders) {
        for (Player staff : proxy.getAllPlayers()) {
            if (staff.hasPermission(permission)) {
                var localized = choices.messages(messages, staff);
                localized.getLines(key, placeholders.apply(staff, localized)).forEach(staff::sendMessage);
            }
        }
    }
}
