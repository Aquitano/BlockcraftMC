package me.blockcraft.replay;

import me.blockcraft.replay.storage.ReplayStore;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;

final class ReplayRetention {

    private record Archive(UUID id, Path path, long bytes, Instant modified) { }

    private ReplayRetention() { }

    static void clean(ReplayStore store, ReplayRepository repository, ReplayConfig config,
                      Set<UUID> active, Instant now, Logger logger) {
        if (!Files.isDirectory(config.directory(), LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var recordings = new HashMap<UUID, Long>();
        try (var files = Files.newDirectoryStream(config.directory(), "*.part")) {
            var expired = now.minusSeconds(config.limits().maxDurationTicks() / 20L + 3600);
            for (Path path : files) {
                var name = path.getFileName().toString();
                if (!name.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.part")
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try {
                    if (Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toInstant().isBefore(expired)) {
                        Files.deleteIfExists(path);
                    } else {
                        recordings.put(UUID.fromString(name.substring(0, 36)), Files.size(path));
                    }
                } catch (NoSuchFileException finished) {
                    continue;
                }
            }
        } catch (IOException error) {
            logger.warn("Could not remove expired incomplete replays", error);
        }
        var archives = new ArrayList<Archive>();
        try (var files = Files.newDirectoryStream(config.directory(), "*.bcr")) {
            for (Path path : files) {
                var name = path.getFileName().toString();
                if (!name.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.bcr")
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                archives.add(new Archive(UUID.fromString(name.substring(0, 36)), path, Files.size(path),
                        Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toInstant()));
            }
        } catch (IOException error) {
            logger.warn("Could not inspect replay retention", error);
            return;
        }
        Set<UUID> favourites;
        try {
            favourites = repository.favourites();
        } catch (RuntimeException error) {
            logger.warn("Could not read replay favourites; retention waits for the next run", error);
            return;
        }
        archives.forEach(archive -> recordings.remove(archive.id()));
        archives.sort(Comparator.comparing(Archive::modified));
        long recording = recordings.values().stream().mapToLong(Long::longValue).sum();
        long total = recording + archives.stream().filter(archive -> !favourites.contains(archive.id())).mapToLong(Archive::bytes).sum();
        long budget = config.maxStoredBytes() - config.limits().maxArchiveBytes();
        int recoveries = 0;
        for (var archive : archives) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            try {
                boolean favourite = favourites.contains(archive.id());
                if (store.kept(archive.id()) != favourite) {
                    store.keep(archive.id(), favourite);
                }
                if (favourite) {
                    continue;
                }
                if (!active.contains(archive.id()) && (archive.modified().isBefore(now.minus(config.retention()))
                        || total > budget)) {
                    repository.remove(archive.id());
                    if (Files.deleteIfExists(archive.path())) {
                        total -= archive.bytes();
                    }
                    Files.deleteIfExists(config.directory().resolve(archive.id() + ".ready"));
                } else if (recoveries < 4 && store.isReady(archive.id())
                        && repository.accessible(archive.id(), new UUID(0, 0), true).isEmpty()) {
                    recoveries++;
                    var saved = store.inspect(archive.id());
                    repository.save(saved);
                }
            } catch (IOException | RuntimeException error) {
                logger.warn("Could not maintain replay {}", archive.id(), error);
            }
        }
    }
}
