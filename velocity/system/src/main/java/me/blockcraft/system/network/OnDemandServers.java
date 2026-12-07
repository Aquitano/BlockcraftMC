package me.blockcraft.system.network;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.GroupState;
import me.blockcraft.common.network.GroupStateRepository;
import me.blockcraft.system.LobbyConnector;
import me.blockcraft.system.PlayerChoices;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.network.OnDemand.Effect;
import me.blockcraft.system.network.OnDemand.Observation;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.slf4j.Logger;

import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Game servers that run only while someone plays (README, "Server discovery and groups"). {@link OnDemand} decides;
 * this carries it out: it asks the waker to start and stop servers, closes a group in the {@link ServerDirectory}
 * before its server stops, sends the players who waited once it is up, and writes every group's state to
 * {@code bc_server_groups} for the lobbies' navigator and signs.
 */
public final class OnDemandServers {

    private final ProxyServer proxy;
    private final OnDemand onDemand;
    private final WakerClient waker;
    private final ServerDirectory directory;
    private final GroupStatePublisher states;
    private final Messages messages;
    private final PlayerChoices choices;
    private final InstantSource clock = InstantSource.system();
    /** One writer, so the table never ends on an older state than the last one decided. */
    private final ExecutorService writes = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("BlockcraftSystem on-demand states").daemon().factory());
    private volatile LobbyConnector lobby;

    public OnDemandServers(ProxyServer proxy, OnDemand onDemand, WakerClient waker, ServerDirectory directory,
                           GroupStateRepository states, Messages messages, Logger logger, PlayerChoices choices) {
        this.proxy = proxy;
        this.onDemand = onDemand;
        this.waker = waker;
        this.directory = directory;
        this.states = new GroupStatePublisher(onDemand.groups(), states::put, () -> states.retain(onDemand.groups()), writes, logger);
        this.messages = messages;
        this.choices = choices;
    }

    /** The connector that sends players who waited; it is built with this, so it is handed over once both exist. */
    public void connect(LobbyConnector lobby) {
        this.lobby = lobby;
    }

    /**
     * A player wants into {@code group} and no server has room. True if on-demand took it on and told the player:
     * the group's server starts, or is already on its way; false leaves the player to the usual messages.
     */
    public boolean request(Player player, String group, TagResolver game) {
        return answer(player, onDemand.request(group, player.getUniqueId(), clock.instant()), game);
    }

    /** As {@link #request}, for a rematch on the server the player just played on, which restarts before it has room. */
    public boolean rejoin(Player player, String group, TagResolver game) {
        return answer(player, onDemand.rejoin(group, player.getUniqueId(), clock.instant()), game);
    }

    /** Starts the group if it sleeps, without queuing anyone; see {@link OnDemand#wake}. */
    public void wake(String group) {
        apply(onDemand.wake(group, clock.instant()));
    }

    public void cancel(Player player) {
        onDemand.cancel(player.getUniqueId());
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            cancel(event.getPlayer());
        }
    }

    private boolean answer(Player player, Optional<OnDemand.Outcome> outcome, TagResolver game) {
        if (outcome.isEmpty()) {
            return false;
        }
        player.sendMessage(choices.messages(messages, player).get(switch (outcome.get().reply()) {
            case STARTING -> "play.starting";
            case WAITING -> "play.waiting";
            case BUSY -> "play.busy";
        }, game));
        apply(outcome.get().effects());
        return true;
    }

    /** After every poll of {@code bc_servers}, once the directory holds what it found. */
    /**
     * Whether a group runs, starts or stops. The proxy stays active until none does, since only its discovery polls
     * put an idle group to sleep.
     */
    public boolean anyAwake() {
        return onDemand.anyAwake();
    }

    public void poll() {
        var seen = new HashMap<String, Observation>();
        for (var group : onDemand.groups()) {
            seen.put(group, new Observation(directory.running(group), directory.idle(group)));
        }
        apply(onDemand.observe(seen, clock.instant()));
        states.retry();
    }

    private void apply(List<Effect> effects) {
        for (var effect : effects) {
            switch (effect) {
                case Effect.Publish publish -> {
                    if (publish.state() != GroupState.DRAINING) {
                        directory.undrain(publish.group());
                    }
                    states.publish(publish.group(), publish.state());
                }
                case Effect.Start start -> waker.start(start.group()).thenAccept(started -> {
                    if (!started) {
                        apply(onDemand.startFailed(start.group(), clock.instant()));
                    }
                });
                case Effect.Stop stop -> {
                    // Someone took a seat between the poll and now: the group stays awake.
                    if (!directory.drainIfIdle(stop.group())) {
                        apply(onDemand.stopped(stop.group(), false, clock.instant()));
                    } else {
                        waker.stop(stop.group()).thenAccept(stopped -> apply(onDemand.stopped(stop.group(), stopped, clock.instant())));
                    }
                }
                case Effect.Admit admit -> admit.players().forEach(id -> onDemand.admit(admit, id, () -> proxy.getPlayer(id)
                        .filter(player -> lobby != null && lobby.isOnLobby(player))
                        .ifPresent(player -> lobby.play(player, admit.group()))));
                case Effect.Fail fail -> fail.players().forEach(id -> proxy.getPlayer(id).ifPresent(player -> {
                    var localized = choices.messages(messages, player);
                    player.sendMessage(localized.get("play.start-failed",
                            lobby == null ? TagResolver.empty() : lobby.game(fail.group(), localized)));
                }));
            }
        }
    }
}
