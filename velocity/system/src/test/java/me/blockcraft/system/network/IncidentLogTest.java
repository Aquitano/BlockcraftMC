package me.blockcraft.system.network;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IncidentLogTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void anIncidentIsOneLineInTodaysFileAndFilesPastTheRetentionGo() throws IOException {
        var directory = folder.getRoot().toPath();
        var expired = Files.writeString(directory.resolve("incidents-2026-11-14.log"), "old\n");
        var kept = Files.writeString(directory.resolve("incidents-2026-11-15.log"), "kept\n");
        var log = new IncidentLog(directory, 14, Clock.fixed(Instant.parse("2026-11-29T10:15:30.250Z"), ZoneOffset.UTC),
                LoggerFactory.getLogger(IncidentLogTest.class));

        log.append(Incidents.Kind.SERVER_LOST, "bedwars", "no heartbeat\nfor 25s");
        log.close();

        assertEquals("2026-11-29T10:15:30Z SERVER_LOST bedwars no heartbeat for 25s\n",
                Files.readString(directory.resolve("incidents-2026-11-29.log")));
        assertFalse(Files.exists(expired));
        assertTrue(Files.exists(kept));
    }
}
