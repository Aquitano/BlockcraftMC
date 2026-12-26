package me.blockcraft.system.network;

import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.system.SystemConfig;
import org.slf4j.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Records when a server keeps lagging and when it runs smoothly again, and tells the Discord webhook. Changes the rate
 * limit swallows are sent there together with the next alert that gets through.
 */
public final class LagAlert {

    private final SystemConfig config;
    private final Messages messages;
    private final Incidents incidents;
    private final AlertWebhook webhook;
    private final LagWatch recorded;
    private final LagWatch watch;

    public LagAlert(SystemConfig config, Messages messages, Incidents incidents, Logger logger) {
        this.config = config;
        this.messages = messages;
        this.incidents = incidents;
        this.webhook = new AlertWebhook(config.alerts(), logger, Instant.EPOCH);
        var sustained = Duration.ofSeconds((long) config.discovery().pollSeconds() * Math.max(0, config.alerts().lagPolls() - 1));
        this.recorded = new LagWatch(config.alerts().lagMspt(), sustained);
        this.watch = new LagWatch(config.alerts().lagMspt(), sustained);
    }

    void check(List<ServerRecord> alive) {
        var now = Instant.now();
        var toRecord = recorded.poll(alive, now);
        toRecord.forEach(change -> incidents.record(change.lagging() ? Incidents.Kind.LAG : Incidents.Kind.LAG_OVER,
                change.server().name(), String.format(Locale.ROOT, "%.1f mspt, %.1f tps",
                        change.server().status().mspt(), change.server().status().tps())));
        recorded.announced(toRecord);
        var changes = watch.poll(alive, now);
        if (changes.isEmpty()) {
            return;
        }
        var text = changes.stream().map(this::text).collect(Collectors.joining("\n"));
        if (webhook.send(text)) {
            watch.announced(changes);
        }
    }

    private String text(LagWatch.Change change) {
        var status = change.server().status();
        return messages.raw(change.lagging() ? "alerts.lag" : "alerts.lag-over")
                .replace("<ip>", config.network().ip())
                .replace("<server>", change.server().name())
                .replace("<mspt>", String.format(Locale.GERMANY, "%.1f", status.mspt()))
                .replace("<tps>", String.format(Locale.GERMANY, "%.1f", status.tps()));
    }
}
