package me.blockcraft.system.network;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Watches the free space of the disk under the proxy's data directory, which on one host is the disk every container,
 * volume and other project shares. Low space is recorded when free space falls below the minimum and recorded as over
 * once it is back {@link #RECOVERY_PERCENT} points above it, so space hovering at the limit is not recorded each poll.
 */
public final class HostDisk implements Runnable {

    /** Other services on the host write and delete gigabytes of temporary data within minutes. */
    private static final int RECOVERY_PERCENT = 3;
    private static final long GB = 1024L * 1024 * 1024;

    private final Path directory;
    private final int minFreePercent;
    private final Incidents incidents;
    private final Logger logger;
    private boolean low;
    private boolean warned;

    public HostDisk(Path directory, int minFreePercent, Incidents incidents, Logger logger) {
        this.directory = directory;
        this.minFreePercent = minFreePercent;
        this.incidents = incidents;
        this.logger = logger;
    }

    @Override
    public synchronized void run() {
        long total;
        long free;
        try {
            var store = Files.getFileStore(directory);
            total = store.getTotalSpace();
            free = store.getUsableSpace();
        } catch (IOException | RuntimeException e) {
            if (!warned) {
                warned = true;
                logger.warn("Cannot read the free space under {}, so a full disk is not recorded", directory, e);
            }
            return;
        }
        int freePercent = (int) (free * 100 / Math.max(1, total));
        poll(freePercent).ifPresent(kind -> incidents.report(kind, "host", "free " + free / GB + " of " + total / GB
                + " GB (" + freePercent + "%, minimum " + minFreePercent + "%)"));
    }

    Optional<Incidents.Kind> poll(int freePercent) {
        if (!low && freePercent < minFreePercent) {
            low = true;
            return Optional.of(Incidents.Kind.DISK_LOW);
        }
        if (low && freePercent >= minFreePercent + RECOVERY_PERCENT) {
            low = false;
            return Optional.of(Incidents.Kind.DISK_OK);
        }
        return Optional.empty();
    }
}
