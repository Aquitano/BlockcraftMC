package me.blockcraft.system.network;

import me.blockcraft.common.message.Messages;
import me.blockcraft.system.SystemConfig;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * What went wrong on the network, written to the {@link IncidentLog} whether or not anyone watches Discord, and posted
 * to the webhook when one is set, each kind at most once per {@code alerts.min-interval-seconds}.
 */
public final class Incidents implements AutoCloseable {

    public enum Kind {
        NO_LOBBY, LOBBY_BACK, LAG, LAG_OVER, WAKER_FAILED, SERVER_LOST, MEMORY_LOW, MEMORY_OK, DISK_LOW, DISK_OK, ANTICHEAT_BURST
    }

    private final IncidentLog log;
    private final SystemConfig config;
    private final Messages messages;
    private final Logger logger;
    private final Map<Kind, AlertWebhook> webhooks = new EnumMap<>(Kind.class);

    public Incidents(Path directory, SystemConfig config, Messages messages, Logger logger) {
        this.log = new IncidentLog(directory, config.alerts().incidentDays(), logger);
        this.config = config;
        this.messages = messages;
        this.logger = logger;
    }

    /** Into the log only, for an alert that posts its own text to the webhook. */
    void record(Kind kind, String server, String detail) {
        log.append(kind, server, detail);
    }

    public void report(Kind kind, String server, String detail) {
        record(kind, server, detail);
        webhook(kind).send(messages.raw("alerts.incident")
                .replace("<ip>", config.network().ip())
                .replace("<incident>", kind + " " + server + " " + detail));
    }

    private synchronized AlertWebhook webhook(Kind kind) {
        return webhooks.computeIfAbsent(kind, ignored -> new AlertWebhook(config.alerts(), logger, Instant.EPOCH));
    }

    @Override
    public void close() {
        log.close();
    }
}
