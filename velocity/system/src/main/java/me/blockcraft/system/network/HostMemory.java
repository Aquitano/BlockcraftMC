package me.blockcraft.system.network;

import me.blockcraft.system.SystemConfig;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Watches the memory of the whole host, which the proxy's container sees in /proc because Docker without lxcfs leaves
 * /proc/meminfo and /proc/vmstat unvirtualised. Memory runs short while MemAvailable is below the minimum or the host
 * swaps pages back in faster than the maximum for {@code swap-polls} polls in a row; a single burst is an idle process
 * paging back in, not a host out of memory. A spell is recorded when it starts and once it has stayed calm for
 * {@code alerts.min-interval-seconds}, so a value hovering at a limit is not recorded on every poll.
 */
public final class HostMemory implements Runnable {

    private static final Path MEMINFO = Path.of("/proc/meminfo");
    private static final Path VMSTAT = Path.of("/proc/vmstat");
    /** pswpin counts pages, which are 4 KiB on x86-64 and on the usual arm64 kernels. */
    private static final long PAGE_BYTES = 4096;
    private static final long MB = 1024 * 1024;

    private final SystemConfig.Alerts.Memory limits;
    private final Duration calm;
    private final Incidents incidents;
    private final Logger logger;
    private final InstantSource clock = InstantSource.system();
    private Optional<Instant> lastPoll = Optional.empty();
    private long lastSwapIns;
    private int swapping;
    private boolean spell;
    private Instant lastLow = Instant.MIN;
    private boolean warned;

    public HostMemory(SystemConfig.Alerts alerts, Incidents incidents, Logger logger) {
        this(alerts.memory(), Duration.ofSeconds(alerts.minIntervalSeconds()), incidents, logger);
    }

    HostMemory(SystemConfig.Alerts.Memory limits, Duration calm, Incidents incidents, Logger logger) {
        this.limits = limits;
        this.calm = calm;
        this.incidents = incidents;
        this.logger = logger;
    }

    @Override
    public synchronized void run() {
        long availableMb;
        long swapIns;
        try {
            availableMb = field(Files.readAllLines(MEMINFO), "MemAvailable:").orElseThrow() / 1024;
            swapIns = field(Files.readAllLines(VMSTAT), "pswpin").orElse(0);
        } catch (IOException | RuntimeException e) {
            if (!warned) {
                warned = true;
                logger.warn("Cannot read the host's memory from /proc, so low memory is not recorded", e);
            }
            return;
        }
        var now = clock.instant();
        long swapInMbPerMinute = lastPoll.map(before -> (swapIns - lastSwapIns) * PAGE_BYTES * 60
                / Math.max(1, Duration.between(before, now).toSeconds()) / MB).orElse(0L);
        lastPoll = Optional.of(now);
        lastSwapIns = swapIns;
        poll(availableMb, swapInMbPerMinute, now).ifPresent(kind -> incidents.report(kind, "host",
                "MemAvailable " + availableMb + " MB (minimum " + limits.minAvailableMb() + "), swap-in "
                        + swapInMbPerMinute + " MB/min (maximum " + limits.maxSwapInMbPerMinute() + ")"));
    }

    /** The kind to record when memory starts running short or has been calm long enough, empty otherwise. */
    Optional<Incidents.Kind> poll(long availableMb, long swapInMbPerMinute, Instant now) {
        swapping = limits.maxSwapInMbPerMinute() > 0 && swapInMbPerMinute > limits.maxSwapInMbPerMinute() ? swapping + 1 : 0;
        boolean low = availableMb < limits.minAvailableMb() || swapping >= limits.swapPolls();
        if (low) {
            lastLow = now;
            if (!spell) {
                spell = true;
                return Optional.of(Incidents.Kind.MEMORY_LOW);
            }
        } else if (spell && !now.isBefore(lastLow.plus(calm))) {
            spell = false;
            return Optional.of(Incidents.Kind.MEMORY_OK);
        }
        return Optional.empty();
    }

    private static OptionalLong field(List<String> lines, String name) {
        return lines.stream().map(line -> line.split("\\s+")).filter(parts -> parts.length > 1 && parts[0].equals(name))
                .mapToLong(parts -> Long.parseLong(parts[1])).findFirst();
    }
}
