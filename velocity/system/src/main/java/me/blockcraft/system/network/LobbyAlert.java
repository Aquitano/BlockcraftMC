package me.blockcraft.system.network;

import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.common.message.Messages;
import me.blockcraft.system.SystemConfig;
import org.slf4j.Logger;

import java.time.Instant;

/**
 * Records when the lobby group has no joinable server left and when one is back, and tells the Discord webhook. A
 * change the rate limit swallows stays unannounced there and is picked up again by the next discovery poll.
 */
public final class LobbyAlert {

    private final ProxyServer proxy;
    private final ServerDirectory directory;
    private final SystemConfig config;
    private final Messages messages;
    private final Incidents incidents;
    private final AlertWebhook webhook;
    private final Instant quietUntil;
    private boolean recordedAvailable = true;
    private boolean announcedAvailable = true;

    public LobbyAlert(ProxyServer proxy, ServerDirectory directory, SystemConfig config, Messages messages,
                      Incidents incidents, Logger logger) {
        this.proxy = proxy;
        this.directory = directory;
        this.config = config;
        this.messages = messages;
        this.incidents = incidents;
        // The proxy is up before its backends are, so the first interval stays quiet; a lobby still missing then is announced.
        var now = Instant.now();
        this.quietUntil = now.plusSeconds(config.alerts().minIntervalSeconds());
        this.webhook = new AlertWebhook(config.alerts(), logger, now);
    }

    void check() {
        boolean available = directory.balance(config.lobbyGroup()).isPresent();
        if (available != recordedAvailable && (available || !Instant.now().isBefore(quietUntil))) {
            recordedAvailable = available;
            incidents.record(available ? Incidents.Kind.LOBBY_BACK : Incidents.Kind.NO_LOBBY, config.lobbyGroup(),
                    proxy.getPlayerCount() + " players online");
        }
        if (available != announcedAvailable && webhook.send(text(available))) {
            announcedAvailable = available;
        }
    }

    private String text(boolean available) {
        return messages.raw(available ? "alerts.lobby-back" : "alerts.no-lobby")
                .replace("<ip>", config.network().ip())
                .replace("<online>", String.valueOf(proxy.getPlayerCount()));
    }
}
