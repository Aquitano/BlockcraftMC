package me.blockcraft.system.friends;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ProxyMessage.FriendsReply;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.sound.FeedbackSound;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.RequestButtons;
import me.blockcraft.system.pack.NetworkPack;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerLookup;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.network.ServerDirectory;
import me.blockcraft.system.welcome.Anniversaries;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Friendships across the network. A friend is an account, not a session, so the list works for players who are
 * offline; a vanished friend counts as offline and a nicked one goes by their nick, like everywhere else.
 */
public final class FriendManager {

    private static final int LISTED_OFFLINE = 10;

    private record Notice(UUID player, UUID friend, LocalDate day) {
    }

    private final ProxyServer proxy;
    private final PlayerLookup lookup;
    private final PlayerVisibility visibility;
    private final PlayerChoices choices;
    private final IgnoreList ignores;
    private final ServerDirectory directory;
    private final SpectateRequests spectating;
    private final FriendRepository repository;
    private final Anniversaries anniversaries;
    private final SystemConfig config;
    private final Messages messages;
    /** Kept in memory only: a proxy restart on the day repeats a notice at most once. */
    private final Set<Notice> noticed = ConcurrentHashMap.newKeySet();
    private LocalDate lastAnniversaryDay;

    public FriendManager(ProxyServer proxy, PlayerLookup lookup, PlayerVisibility visibility, PlayerChoices choices,
                         IgnoreList ignores, ServerDirectory directory, SpectateRequests spectating, FriendRepository repository,
                         Anniversaries anniversaries, SystemConfig config, Messages messages) {
        this.proxy = proxy;
        this.lookup = lookup;
        this.visibility = visibility;
        this.choices = choices;
        this.ignores = ignores;
        this.directory = directory;
        this.spectating = spectating;
        this.repository = repository;
        this.anniversaries = anniversaries;
        this.config = config;
        this.messages = messages;
    }

    public void add(Player sender, String name) {
        findVisible(sender, name).ifPresent(target -> {
            if (target.uuid().equals(sender.getUniqueId())) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.self"));
                return;
            }
            if (repository.areFriends(sender.getUniqueId(), target.uuid())) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.already", named(target)));
                return;
            }
            if (repository.requestsTo(sender.getUniqueId(), config.friends().requestMinutes()).stream()
                    .anyMatch(request -> request.uuid().equals(target.uuid()))) {
                if (ignoresSender(target, sender)) {
                    sender.sendMessage(choices.messages(messages, sender).get("friends.requests-disabled", named(target)));
                } else {
                    accept(sender, target);
                }
                return;
            }
            int max = config.friends().max();
            if (repository.countFriends(sender.getUniqueId()) >= max) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.full", Formatter.number("max", max)));
                return;
            }
            if (repository.countFriends(target.uuid()) >= max) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.target-full", named(target)));
                return;
            }
            if (!takesRequests(target) || ignoresSender(target, sender)) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.requests-disabled", named(target)));
                return;
            }
            if (repository.hasOpenRequest(sender.getUniqueId(), target.uuid(), config.friends().requestMinutes())) {
                sender.sendMessage(choices.messages(messages, sender).get("friends.already-requested", named(target)));
                return;
            }
            repository.request(sender.getUniqueId(), target.uuid());
            sender.sendMessage(choices.messages(messages, sender).get("friends.requested", named(target),
                    Formatter.number("minutes", config.friends().requestMinutes())));
            target.online().ifPresent(online -> invite(online, sender));
        });
    }

    private boolean takesRequests(PlayerLookup.Target target) {
        return target.online().isPresent()
                ? choices.enabled(target.uuid(), PlayerSetting.FRIEND_REQUESTS)
                : choices.storedEnabled(target.uuid(), PlayerSetting.FRIEND_REQUESTS);
    }

    private boolean ignoresSender(PlayerLookup.Target target, Player sender) {
        return target.online().isPresent()
                ? ignores.ignores(target.uuid(), sender.getUniqueId())
                : ignores.storedIgnores(target.uuid(), sender.getUniqueId());
    }

    public void accept(Player player, String name) {
        var requests = repository.requestsTo(player.getUniqueId(), config.friends().requestMinutes());
        findRelated(player, name, requests, "friends.no-request").ifPresent(requester -> accept(player, requester));
    }

    private void accept(Player player, PlayerLookup.Target requester) {
        int max = config.friends().max();
        if (repository.countFriends(player.getUniqueId()) >= max) {
            player.sendMessage(choices.messages(messages, player).get("friends.full", Formatter.number("max", max)));
            return;
        }
        if (repository.countFriends(requester.uuid()) >= max) {
            player.sendMessage(choices.messages(messages, player).get("friends.target-full", named(requester)));
            return;
        }
        if (!repository.accept(requester.uuid(), player.getUniqueId(), config.friends().requestMinutes())) {
            player.sendMessage(choices.messages(messages, player).get("friends.no-request", named(requester)));
            return;
        }
        player.sendMessage(choices.messages(messages, player).get("friends.accepted", named(requester)));
        requester.online().ifPresent(online ->
                online.sendMessage(choices.messages(messages, online).get("friends.accepted-by", Placeholder.unparsed("player", shownName(player)))));
    }

    public void deny(Player player, String name) {
        var requests = repository.requestsTo(player.getUniqueId(), config.friends().requestMinutes());
        findRelated(player, name, requests, "friends.no-request").ifPresent(requester -> {
            if (!repository.deleteRequest(requester.uuid(), player.getUniqueId())) {
                player.sendMessage(choices.messages(messages, player).get("friends.no-request", named(requester)));
                return;
            }
            player.sendMessage(choices.messages(messages, player).get("friends.denied", named(requester)));
        });
    }

    public void remove(Player player, String name) {
        findRelated(player, name, repository.friendsOf(player.getUniqueId()), "friends.not-a-friend").ifPresent(friend -> {
            if (!repository.remove(player.getUniqueId(), friend.uuid())) {
                player.sendMessage(choices.messages(messages, player).get("friends.not-a-friend", named(friend)));
                return;
            }
            player.sendMessage(choices.messages(messages, player).get("friends.removed", named(friend)));
            friend.online().ifPresent(online ->
                    online.sendMessage(choices.messages(messages, online).get("friends.removed-by", Placeholder.unparsed("player", shownName(player)))));
        });
    }

    public void list(Player player) {
        var requests = requestNames(player);
        requests.forEach(name -> player.sendMessage(choices.messages(messages, player).get("friends.list-request", Placeholder.unparsed("player", name))
                .clickEvent(ClickEvent.suggestCommand("/friend accept " + name))
                .hoverEvent(HoverEvent.showText(choices.messages(messages, player).get("friends.list-request-hover", Placeholder.unparsed("player", name))))));
        var friends = entriesFor(player);
        var localized = choices.messages(messages, player);
        if (friends.isEmpty()) {
            player.sendMessage(localized.get("friends.list-empty"));
            return;
        }
        player.sendMessage(localized.get("friends.list-header", Formatter.number("count", friends.size()),
                Formatter.number("max", config.friends().max())));
        var byPresence = friends.stream().collect(Collectors.partitioningBy(FriendsReply.Entry::online));
        for (var friend : byPresence.get(true)) {
            var name = Placeholder.unparsed("player", friend.name());
            player.sendMessage(localized.get("friends.list-online", name,
                            Placeholder.component("server", LobbyConnector.titleOn(directory, friend.server(), localized)))
                    .clickEvent(ClickEvent.runCommand("/friend jump " + friend.name()))
                    .hoverEvent(HoverEvent.showText(localized.get("friends.list-online-hover", name))));
        }
        var offline = byPresence.get(false);
        offline.stream().limit(LISTED_OFFLINE).forEach(friend ->
                player.sendMessage(localized.get("friends.list-offline", Placeholder.unparsed("player", friend.name()))));
        if (offline.size() > LISTED_OFFLINE) {
            player.sendMessage(localized.get("friends.list-more-offline", Formatter.number("count", offline.size() - LISTED_OFFLINE)));
        }
    }

    public void jump(Player player, String name) {
        findRelated(player, name, repository.friendsOf(player.getUniqueId()), "friends.not-a-friend").ifPresent(friend -> {
            var server = friend.online().flatMap(Player::getCurrentServer).map(connection -> connection.getServer());
            if (server.isEmpty()) {
                player.sendMessage(choices.messages(messages, player).get("friends.offline", named(friend)));
                return;
            }
            if (player.getCurrentServer().map(current -> current.getServer().equals(server.get())).orElse(false)) {
                player.sendMessage(choices.messages(messages, player).get("friends.already-there", named(friend)));
                return;
            }
            String target = server.get().getServerInfo().getName();
            var where = Placeholder.component("server", LobbyConnector.titleOn(directory, target, choices.messages(messages, player)));
            var outcome = spectating.jump(player, friend.uuid(), server.get());
            if (outcome == ServerDirectory.Refusal.CLOSED) {
                player.sendMessage(choices.messages(messages, player).get("friends.unavailable", named(friend)));
            } else if (outcome instanceof ServerDirectory.Sent sent && sent.watching()) {
                player.sendMessage(choices.messages(messages, player).get("friends.watching", named(friend), where));
            } else if (outcome instanceof ServerDirectory.Sent) {
                player.sendMessage(choices.messages(messages, player).get("friends.jumping", named(friend), where));
            }
        });
    }

    /** What the lobby's friends menu draws: every friend once, with where they are right now. */
    public List<FriendsReply.Entry> entriesFor(Player player) {
        return repository.friendsOf(player.getUniqueId()).stream().map(friend -> {
            var online = visibleOnline(player, friend.uuid());
            String server = online.map(CommandSupport::currentServer).orElse("");
            return new FriendsReply.Entry(online.map(other -> visibility.nameFor(player, other)).orElse(friend.name()), online.isPresent(), server,
                    directory.isWatchable(server), friend.days(config.calendar().today(), config.calendar().zone()));
        }).toList();
    }

    public List<String> requestNames(Player player) {
        return repository.requestsTo(player.getUniqueId(), config.friends().requestMinutes()).stream()
                .map(friend -> nameFor(player, friend)).toList();
    }

    public List<String> friendNames(Player player) {
        return repository.friendsOf(player.getUniqueId()).stream().map(friend -> nameFor(player, friend)).toList();
    }

    public List<String> onlineFriendNames(Player player) {
        return repository.friendsOf(player.getUniqueId()).stream()
                .flatMap(friend -> visibleOnline(player, friend.uuid()).stream())
                .map(friend -> visibility.nameFor(player, friend)).toList();
    }

    public void announceJoin(Player player) {
        var today = config.calendar().today();
        var friends = repository.friendsOf(player.getUniqueId());
        for (var friend : friends) {
            announceFriendshipDay(player, friend, today);
            proxy.getPlayer(friend.uuid()).ifPresent(other -> announceFriendshipDay(other,
                    new Friend(player.getUniqueId(), player.getUsername(), friend.createdAt()), today));
        }
        var friendIds = friends.stream().map(Friend::uuid).toList();
        var years = anniversaries.years(player.getUniqueId());
        if (years.isEmpty()) {
            announce(player, friendIds, "friends.joined");
        } else if (years.getAsInt() == 1) {
            announce(player, friendIds, "friends.joined-anniversary-one");
        } else {
            announce(player, friendIds, "friends.joined-anniversary", Formatter.number("years", years.getAsInt()));
        }
    }

    public synchronized void announceAnniversaries() {
        var today = config.calendar().today();
        if (today.equals(lastAnniversaryDay)) {
            return;
        }
        noticed.removeIf(notice -> !notice.day().equals(today));
        var players = proxy.getAllPlayers().stream().filter(player -> player.getCurrentServer().isPresent()).toList();
        if (!players.isEmpty()) {
            var friends = repository.friendsOf(players.stream().map(Player::getUniqueId).toList());
            for (var player : players) {
                for (var friend : friends.getOrDefault(player.getUniqueId(), List.of())) {
                    announceFriendshipDay(player, friend, today);
                }
            }
        }
        lastAnniversaryDay = today;
    }

    private void announceFriendshipDay(Player player, Friend friend, LocalDate today) {
        var years = friend.anniversary(today, config.calendar().zone());
        var online = proxy.getPlayer(friend.uuid());
        if (years.isEmpty() || ignores.ignores(player.getUniqueId(), friend.uuid())
                || online.filter(other -> !visibility.canSee(player, other)).isPresent()) {
            return;
        }
        if (noticed.add(new Notice(player.getUniqueId(), friend.uuid(), today))) {
            player.sendMessage(choices.messages(messages, player).get(years.getAsInt() == 1 ? "friends.anniversary-one" : "friends.anniversary",
                    Placeholder.unparsed("player", online.map(visibility::shownName).orElse(friend.name())),
                    Formatter.number("years", years.getAsInt())));
        }
    }

    public void announceQuit(Player player) {
        announce(player, repository.friendUuidsOf(player.getUniqueId()), "friends.left");
    }

    /** How many of the player's friends are online and not vanished; the player need not be online themselves. */
    public int onlineCount(UUID player) {
        return (int) repository.friendUuidsOf(player).stream()
                .flatMap(friend -> proxy.getPlayer(friend).stream())
                .filter(friend -> !visibility.isVanished(friend))
                .count();
    }

    public void purgeExpiredRequests() {
        repository.deleteExpiredRequests(config.friends().requestMinutes());
    }

    private void announce(Player player, List<UUID> friends, String key, TagResolver... details) {
        var line = TagResolver.resolver(Placeholder.unparsed("player", shownName(player)), TagResolver.resolver(details));
        for (UUID friendId : friends) {
            proxy.getPlayer(friendId)
                    .filter(friend -> visibility.canSee(friend, player))
                    .ifPresent(friend -> friend.sendMessage(choices.messages(messages, friend).get(key, line)));
        }
    }

    private void invite(Player invitee, Player requester) {
        var name = Placeholder.unparsed("player", shownName(requester));
        invitee.sendMessage(choices.messages(messages, invitee).get("friends.request-received", name));
        if (choices.enabled(invitee, PlayerSetting.SOUNDS)) {
            invitee.playSound(FeedbackSound.NOTIFY.sound(NetworkPack.applied(invitee)));
        }
        var localized = choices.messages(messages, invitee);
        invitee.sendMessage(RequestButtons.line(localized, "friends.request-buttons",
                new RequestButtons.Answer("/friend accept " + shownName(requester), localized.get("friends.request-accept-hover", name)),
                new RequestButtons.Answer("/friend deny " + shownName(requester), localized.get("friends.request-deny-hover", name))));
    }

    /** Tells the sender when nobody goes by that name, so every caller can act on a hit alone. */
    private Optional<PlayerLookup.Target> findVisible(Player sender, String name) {
        return lookup.findVisible(sender, name, choices.messages(messages, sender).get("friends.unknown", Placeholder.unparsed("player", name)))
                .map(found -> new PlayerLookup.Target(found.uuid(),
                        found.online().map(online -> visibility.nameFor(sender, online)).orElse(found.name()), found.online()));
    }

    private Optional<PlayerLookup.Target> findRelated(Player player, String name, List<Friend> related, String missing) {
        // An account name already on the list stays usable without revealing the nick or presence behind it.
        var account = related.stream().filter(friend -> friend.name().equalsIgnoreCase(name)).findFirst()
                .map(friend -> new PlayerLookup.Target(friend.uuid(), friend.name(), visibleOnline(player, friend.uuid())
                        .filter(online -> visibility.nick(online).isEmpty() || visibility.seesRealNames(player))));
        var target = account.or(() -> visibility.matches(player, name).stream()
                .filter(online -> related.stream().anyMatch(friend -> friend.uuid().equals(online.getUniqueId())))
                .findFirst()
                .map(online -> new PlayerLookup.Target(online.getUniqueId(), visibility.nameFor(player, online), Optional.of(online))));
        if (target.isEmpty()) {
            player.sendMessage(choices.messages(messages, player).get(missing, Placeholder.unparsed("player", name)));
        }
        return target;
    }

    private Optional<Player> visibleOnline(Player viewer, UUID friend) {
        return proxy.getPlayer(friend).filter(online -> visibility.canSee(viewer, online));
    }

    private String nameFor(Player viewer, Friend friend) {
        return visibleOnline(viewer, friend.uuid()).map(online -> visibility.nameFor(viewer, online)).orElse(friend.name());
    }

    private TagResolver named(PlayerLookup.Target target) {
        return Placeholder.unparsed("player", target.name());
    }

    private String shownName(Player player) {
        return visibility.shownName(player);
    }
}
