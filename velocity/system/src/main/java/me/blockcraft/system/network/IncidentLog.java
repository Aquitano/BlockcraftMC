package me.blockcraft.system.network;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;

/**
 * One line per incident, {@code <UTC time> <kind> <server> <detail>}, in {@code incidents-<UTC date>.log}, so whoever
 * looks into a reported problem can read what the proxy saw. Lines are written on a thread of their own, as callers
 * include Velocity's event threads, and files older than {@code days} are deleted at startup and with every write.
 */
final class IncidentLog implements AutoCloseable {

    private static final String PREFIX = "incidents-";
    private static final String SUFFIX = ".log";

    private final Path directory;
    private final int days;
    private final Clock clock;
    private final Logger logger;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("BlockcraftSystem incidents").daemon().factory());

    IncidentLog(Path directory, int days, Logger logger) {
        this(directory, days, Clock.systemUTC(), logger);
    }

    IncidentLog(Path directory, int days, Clock clock, Logger logger) {
        this.directory = directory;
        this.days = days;
        this.clock = clock;
        this.logger = logger;
        writer.execute(() -> prune(clock.instant()));
    }

    void append(Incidents.Kind kind, String server, String detail) {
        var at = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        var line = at + " " + kind + " " + (server.isBlank() ? "-" : server) + " " + detail.replaceAll("\\R", " ") + "\n";
        try {
            writer.execute(() -> write(at, line));
        } catch (RejectedExecutionException closed) {
            logger.warn("The incident log is closed, dropped: {}", line.strip());
        }
    }

    private void write(Instant at, String line) {
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(PREFIX + LocalDate.ofInstant(at, ZoneOffset.UTC) + SUFFIX), line,
                    StandardCharsets.UTF_8, CREATE, APPEND);
        } catch (IOException e) {
            logger.warn("Could not write the incident {}", line.strip(), e);
        }
        prune(at);
    }

    private void prune(Instant now) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        var oldest = LocalDate.ofInstant(now, ZoneOffset.UTC).minusDays(days);
        try (var files = Files.newDirectoryStream(directory, PREFIX + "*" + SUFFIX)) {
            for (var file : files) {
                var name = file.getFileName().toString();
                try {
                    if (LocalDate.parse(name.substring(PREFIX.length(), name.length() - SUFFIX.length())).isBefore(oldest)) {
                        Files.delete(file);
                    }
                } catch (DateTimeParseException notOurs) {
                    // Left alone: someone else's file that happens to match the pattern.
                }
            }
        } catch (IOException e) {
            logger.warn("Could not delete old incident logs in {}", directory, e);
        }
    }

    /** Waits briefly for the lines still queued, so an incident right before a shutdown is not lost. */
    @Override
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                logger.warn("Incidents were still being written at shutdown");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
