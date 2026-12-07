package me.blockcraft.system.duel;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import me.blockcraft.common.duel.DuelRules;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.PlayerVisibility;
import me.blockcraft.system.RequestButtons;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.network.OnDemandServers;
import me.blockcraft.system.network.ProxyChannel;
import me.blockcraft.system.network.ServerDirectory;
import me.blockcraft.system.party.PartyManager;
import me.blockcraft.system.ranked.RankedQueue;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class DuelChallenges {
    public record Settings(int setupSeconds, int inviteSeconds, int transferSeconds, int cooldownSeconds) { }

    private static final class Challenge {
        final UUID ticket = UUID.randomUUID();
        final Player sender;
        final Player target;
        final Set<UUID> players;
        final Set<UUID> arrived = new HashSet<>();
        Instant expires;
        DuelRules rules;
        String server;
        boolean accepted;
        boolean cancelled;
        int transfers;

        Challenge(Player sender, Player target, Instant expires) {
            this.sender = sender;
            this.target = target;
            this.players = Set.of(sender.getUniqueId(), target.getUniqueId());
            this.expires = expires;
        }

        boolean invited() {
            return rules != null;
        }

        Player other(Player player) {
            return player == sender ? target : sender;
        }
    }

    private final Map<UUID, Challenge> pending = new HashMap<>();
    private final Map<UUID, Instant> cooldowns = new HashMap<>();
    private final ProxyServer proxy;
    private final ServerDirectory directory;
    private final LobbyConnector lobby;
    private final PartyManager parties;
    private final RankedQueue ranked;
    private final PlayerVisibility visibility;
    private final PlayerChoices choices;
    private final IgnoreList ignores;
    private final Optional<OnDemandServers> onDemand;
    private final Messages messages;
    private final Clock clock;
    private final String group;
    private final Settings settings;

    public DuelChallenges(ProxyServer proxy, ServerDirectory directory, LobbyConnector lobby, PartyManager parties,
                          RankedQueue ranked, PlayerVisibility visibility, PlayerChoices choices, IgnoreList ignores,
                          Optional<OnDemandServers> onDemand, Messages messages, Clock clock, me.blockcraft.system.SystemConfig config) {
        this.proxy = proxy;
        this.directory = directory;
        this.lobby = lobby;
        this.parties = parties;
        this.ranked = ranked;
        this.visibility = visibility;
        this.choices = choices;
        this.ignores = ignores;
        this.onDemand = onDemand;
        this.messages = messages;
        this.clock = clock;
        this.group = config.ranked().queue().group();
        this.settings = config.duels();
    }

    public BrigadierCommand command(CommandSupport support) {
        var root = BrigadierCommand.literalArgumentBuilder("duel").executes(support.asPlayer((player, context) ->
                player.sendMessage(choices.messages(messages, player).get("duel.usage"))));
        for (String action : new String[]{"accept", "decline", "cancel"}) {
            root.then(BrigadierCommand.literalArgumentBuilder(action)
                    .executes(support.asPlayer((player, context) -> answerCurrent(player, action)))
                    .then(BrigadierCommand.requiredArgumentBuilder("ticket", StringArgumentType.word())
                            .executes(support.asPlayer((player, context) -> answer(player, action, StringArgumentType.getString(context, "ticket"))))));
        }
        root.then(support.playerArgument("player").executes(support.asPlayer((player, context) ->
                request(player, StringArgumentType.getString(context, "player")))));
        return new BrigadierCommand(root);
    }

    private synchronized void answerCurrent(Player player, String action) {
        var challenge = pending.get(player.getUniqueId());
        if (challenge == null) player.sendMessage(choices.messages(messages, player).get("duel.expired"));
        else answer(player, action, challenge.ticket.toString());
    }

    private boolean available(Player player) {
        return busy(player).isEmpty();
    }

    private Optional<String> busy(Player player) {
        if (!player.isActive() || here(player).filter(directory::isLobby).isEmpty()) return Optional.of("not-in-lobby");
        if (parties.isInParty(player.getUniqueId())) return Optional.of("in-party");
        if (ranked.isWaiting(player.getUniqueId())) return Optional.of("in-queue");
        if (visibility.isVanished(player)) return Optional.of("vanished");
        return Optional.empty();
    }

    private Optional<String> here(Player player) {
        return player.getCurrentServer().map(connection -> connection.getServerInfo().getName());
    }

    private boolean reachable(Player sender, Player target) {
        return visibility.canSee(sender, target) && !ignores.ignores(sender, target) && !ignores.ignores(target, sender)
                && choices.enabled(target, PlayerSetting.DUEL_INVITES);
    }

    public synchronized void request(Player sender, String name) {
        var candidates = visibility.matches(sender, name);
        if (candidates.size() != 1) {
            sender.sendMessage(choices.messages(messages, sender).get(candidates.isEmpty() ? "player-unknown" : "player-ambiguous", Placeholder.unparsed("player", name)));
            return;
        }
        request(sender, candidates.getFirst());
    }

    /** {@code /duel <player>} or a strike with the lobby's challenge sword: answers the target's challenge if there is one. */
    public synchronized void request(Player sender, UUID target) {
        proxy.getPlayer(target).filter(player -> visibility.canSee(sender, player)).ifPresent(player -> request(sender, player));
    }

    private void request(Player sender, Player target) {
        var current = pending.get(sender.getUniqueId());
        if (current != null && current.sender == target && current.invited() && !current.accepted
                && clock.instant().isBefore(current.expires)) {
            accept(current);
            return;
        }
        if (current != null && current.sender == sender && current.target == target && !current.invited()) {
            ProxyChannel.send(sender, new ProxyMessage.DuelSetup(current.ticket, target.getUniqueId(), visibility.shownName(target)));
            return;
        }
        var refusal = refusal(sender, target);
        if (refusal.isPresent()) {
            sender.sendMessage(refusal.get());
            return;
        }
        var challenge = new Challenge(sender, target, clock.instant().plusSeconds(settings.setupSeconds()));
        cooldowns.put(sender.getUniqueId(), clock.instant().plusSeconds(settings.cooldownSeconds()));
        // The target only becomes part of the challenge once an invitation reaches them.
        pending.put(sender.getUniqueId(), challenge);
        ProxyChannel.send(sender, new ProxyMessage.DuelSetup(challenge.ticket, target.getUniqueId(), visibility.shownName(target)));
        onDemand.ifPresent(servers -> servers.wake(group));
    }

    /** Whether the target ignores the sender or turned invites off stays hidden behind the vague {@code duel.unavailable}. */
    private Optional<Component> refusal(Player sender, Player target) {
        var messages = choices.messages(this.messages, sender);
        if (sender.equals(target)) return Optional.of(messages.get("duel.self"));
        var own = busy(sender);
        if (own.isPresent()) return Optional.of(messages.get("duel.busy." + own.get()));
        if (pending.containsKey(sender.getUniqueId())) return Optional.of(messages.get("duel.pending"));
        var cooldown = cooldowns.get(sender.getUniqueId());
        if (cooldown != null && clock.instant().isBefore(cooldown)) {
            long seconds = Math.ceilDiv(Duration.between(clock.instant(), cooldown).toMillis(), 1000);
            return Optional.of(messages.get("duel.cooldown", Formatter.number("seconds", seconds), Formatter.choice("unit", seconds)));
        }
        if (!reachable(sender, target)) return Optional.of(messages.get("duel.unavailable"));
        if (!available(target) || pending.containsKey(target.getUniqueId())) {
            return Optional.of(messages.get("duel.target-busy", Placeholder.unparsed("player", visibility.shownName(target))));
        }
        return Optional.empty();
    }

    private void prepare(Challenge challenge) {
        var server = directory.reserveDuel(group, challenge.players);
        if (server.isEmpty()) {
            onDemand.ifPresent(servers -> servers.wake(group));
            return;
        }
        challenge.server = server.get().getServerInfo().getName();
        challenge.expires = clock.instant().plusSeconds(settings.transferSeconds());
        transfer(challenge, challenge.sender, server.get());
        transfer(challenge, challenge.target, server.get());
    }

    private void transfer(Challenge challenge, Player player, RegisteredServer server) {
        challenge.transfers++;
        if (directory.join(player, server, ServerDirectory.Access.SEAT) instanceof ServerDirectory.Sent sent) {
            sent.arrivals().getFirst().thenAccept(arrived -> transferred(challenge, player, arrived));
        } else {
            transferred(challenge, player, false);
        }
    }

    private synchronized void transferred(Challenge challenge, Player player, boolean arrived) {
        challenge.transfers--;
        if (!arrived) cancel(challenge);
        if (challenge.cancelled) {
            if (arrived) returnToLobby(challenge, player);
            if (challenge.transfers == 0) directory.releaseDuel(challenge.server, challenge.players);
        }
    }

    public synchronized void invite(Player sender, ProxyMessage.DuelInvitation invitation) {
        var challenge = pending.get(sender.getUniqueId());
        if (challenge == null || challenge.sender != sender || !challenge.ticket.equals(invitation.ticket())
                || challenge.invited() || !clock.instant().isBefore(challenge.expires)
                || !available(sender) || !reachable(sender, challenge.target)) {
            sender.sendMessage(choices.messages(messages, sender).get("duel.expired"));
            return;
        }
        if (!available(challenge.target) || pending.containsKey(challenge.target.getUniqueId())) {
            cancel(challenge, choices.messages(messages, challenge.sender).get("duel.target-busy", Placeholder.unparsed("player", visibility.shownName(challenge.target))), null);
            return;
        }
        pending.put(challenge.target.getUniqueId(), challenge);
        var targetMessages = choices.messages(messages, challenge.target);
        var senderMessages = choices.messages(messages, sender);
        var rules = invitation.rules();
        challenge.rules = rules;
        challenge.expires = clock.instant().plusSeconds(settings.inviteSeconds());
        challenge.target.sendMessage(targetMessages.get("duel.invitation", Placeholder.unparsed("player", visibility.shownName(sender)),
                Placeholder.component("mode", targetMessages.get("duel.mode." + rules.mode())),
                Placeholder.component("combat", targetMessages.get(rules.legacy() ? "duel.legacy" : "duel.modern")),
                Formatter.number("games", rules.bestOf()), Formatter.number("seconds", settings.inviteSeconds())));
        challenge.target.sendMessage(RequestButtons.line(targetMessages, "duel.buttons",
                new RequestButtons.Answer("/duel accept " + challenge.ticket, targetMessages.get("duel.accept-hover")),
                new RequestButtons.Answer("/duel decline " + challenge.ticket, targetMessages.get("duel.decline-hover"))));
        sender.sendMessage(senderMessages.get("duel.sent").clickEvent(ClickEvent.runCommand("/duel cancel " + challenge.ticket))
                .hoverEvent(senderMessages.get("duel.cancel-hover")));
    }

    public synchronized void answer(Player player, String action, String ticket) {
        var challenge = pending.get(player.getUniqueId());
        if (challenge == null || !challenge.ticket.toString().equals(ticket) || !clock.instant().isBefore(challenge.expires)) {
            player.sendMessage(choices.messages(messages, player).get("duel.expired"));
            return;
        }
        if (action.equals("cancel") && challenge.sender == player) {
            cancel(challenge);
        } else if (action.equals("decline") && challenge.target == player) {
            cancel(challenge, choices.messages(messages, challenge.sender).get("duel.declined", Placeholder.unparsed("player", visibility.shownName(player))),
                    choices.messages(messages, challenge.target).get("duel.you-declined"));
        } else if (action.equals("accept") && challenge.target == player && challenge.invited() && !challenge.accepted) {
            accept(challenge);
        }
    }

    private void accept(Challenge challenge) {
        if (!available(challenge.sender) || !available(challenge.target) || !reachable(challenge.sender, challenge.target)) {
            cancel(challenge);
            return;
        }
        challenge.accepted = true;
        challenge.expires = clock.instant().plusSeconds(settings.setupSeconds());
        challenge.sender.sendMessage(choices.messages(messages, challenge.sender).get("duel.accepted", Placeholder.unparsed("player", visibility.shownName(challenge.target))));
        challenge.target.sendMessage(choices.messages(messages, challenge.target).get("duel.you-accepted"));
        prepare(challenge);
    }

    public synchronized void cancel(Player sender, UUID ticket) {
        var challenge = pending.get(sender.getUniqueId());
        if (challenge != null && challenge.sender == sender && challenge.ticket.equals(ticket)) cancel(challenge);
    }

    private void cancel(Challenge challenge) {
        cancel(challenge, choices.messages(messages, challenge.sender).get("duel.cancelled"), choices.messages(messages, challenge.target).get("duel.cancelled"));
    }

    private synchronized void cancel(Challenge challenge, Component toSender, Component toTarget) {
        if (!pending.remove(challenge.sender.getUniqueId(), challenge)) return;
        pending.remove(challenge.target.getUniqueId(), challenge);
        challenge.cancelled = true;
        if (challenge.server != null && challenge.transfers == 0) directory.releaseDuel(challenge.server, challenge.players);
        for (var player : new Player[]{challenge.sender, challenge.target}) {
            if (player.isActive()) {
                var notice = player == challenge.sender ? toSender : challenge.invited() ? toTarget : null;
                if (notice != null) player.sendMessage(notice);
                returnToLobby(challenge, player);
            }
        }
    }

    private void returnToLobby(Challenge challenge, Player player) {
        if (player.isActive() && here(player).filter(server -> server.equals(challenge.server)).isPresent()) {
            ProxyChannel.send(player, new ProxyMessage.DuelCancelled(challenge.ticket));
            lobby.send(player);
        }
    }

    public synchronized void tick() {
        cooldowns.values().removeIf(until -> !clock.instant().isBefore(until));
        for (var challenge : new HashSet<>(pending.values())) {
            if (challenge.accepted && challenge.server == null && !clock.instant().isBefore(challenge.expires)) {
                cancel(challenge, choices.messages(messages, challenge.sender).get("duel.no-arena"), choices.messages(messages, challenge.target).get("duel.no-arena"));
            } else if (!clock.instant().isBefore(challenge.expires) || !challenge.sender.isActive() || !challenge.target.isActive()
                    || !reachable(challenge.sender, challenge.target) || visibility.isVanished(challenge.sender) || visibility.isVanished(challenge.target)
                    || parties.isInParty(challenge.sender.getUniqueId()) || parties.isInParty(challenge.target.getUniqueId())
                    || ranked.isWaiting(challenge.sender.getUniqueId()) || ranked.isWaiting(challenge.target.getUniqueId())) {
                cancel(challenge);
            } else if (challenge.server == null && (!available(challenge.sender) || !available(challenge.target))) {
                cancel(challenge);
            } else if (challenge.accepted && challenge.server == null) {
                prepare(challenge);
            }
        }
    }

    @Subscribe
    public synchronized void onConnect(ServerPostConnectEvent event) {
        var player = event.getPlayer();
        var challenge = pending.get(player.getUniqueId());
        if (challenge == null || challenge.server == null) return;
        if (!here(player).filter(challenge.server::equals).isPresent()) {
            cancel(challenge);
            return;
        }
        ProxyChannel.send(player, new ProxyMessage.DuelMatch(challenge.ticket, challenge.other(player).getUniqueId(), challenge.rules));
        challenge.arrived.add(player.getUniqueId());
        if (challenge.arrived.equals(challenge.players)) {
            pending.remove(challenge.sender.getUniqueId(), challenge);
            pending.remove(challenge.target.getUniqueId(), challenge);
            directory.releaseDuel(challenge.server, challenge.players);
        }
    }

    @Subscribe
    public synchronized void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            var challenge = pending.get(event.getPlayer().getUniqueId());
            if (challenge != null) cancel(challenge);
        }
    }
}
