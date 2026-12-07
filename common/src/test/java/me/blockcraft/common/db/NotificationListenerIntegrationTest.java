package me.blockcraft.common.db;

import me.blockcraft.common.moderation.Setting;
import me.blockcraft.common.moderation.SettingsRepository;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRepository;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Runs against the PostgreSQL named by {@code BLOCKCRAFT_TEST_DB_PORT} and is skipped without it. */
public class NotificationListenerIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    private static final Instant START = Instant.parse("2026-12-07T03:00:00Z");

    private Database db;
    private final BlockingQueue<String> payloads = new LinkedBlockingQueue<>();
    private final Semaphore resyncs = new Semaphore(0);

    @Before
    public void migrate() {
        db = database.db();
        db.migrate();
    }

    @Test
    public void resyncsAfterTheConnectionDropsAndKeepsDelivering() throws InterruptedException {
        listen("bc_settings");
        var settings = new SettingsRepository(db);

        settings.setEnabled(Setting.GLOBAL_MUTE, true);
        assertEquals("globalmute", payloads.poll(10, SECONDS));

        db.queryOne("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE application_name = 'test listener'", row -> true);
        assertTrue(resyncs.tryAcquire(10, SECONDS));
        settings.clear(Setting.GLOBAL_MUTE);
        assertEquals("globalmute", payloads.poll(10, SECONDS));
    }

    @Test
    public void serversNotifyOnWhatTheProxyRoutesByAndPlayerCountsButNotOnHeartbeats() throws InterruptedException {
        listen("bc_servers");
        var servers = new ServerRepository(db);
        var lobby = new ServerIdentity("lobby-1", "lobby", "10.0.0.2", 25565);

        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 0, 100, 20, 1), false);
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 0, 100, 19.5, 4), false);
        servers.occupancy(Map.of("lobby-1", 4));
        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 3, 100, 19.5, 4), false);
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.heartbeat(lobby, new ServerStatus(ServerState.INGAME, 3, 100, 20, 1), false);
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.delete("lobby-1");
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        assertNull(payloads.poll(1, SECONDS));
    }

    @Test
    public void holdsNoConnectionWhileQuietAndResyncsEverySubscriberOnWake() throws InterruptedException {
        var quiet = new QuietMode(Duration.ofSeconds(60));
        var settings = new SettingsRepository(db);
        try (var server = database.connect("quiet", quiet)) {
            server.listen("bc_settings", payloads::add, resyncs::release);
            assertTrue(resyncs.tryAcquire(10, SECONDS));

            quiet.observe(false, START);
            quiet.observe(false, START.plusSeconds(60));
            awaitConnections("quiet%", 0);
            var late = new Semaphore(0);
            server.listen("bc_settings", payload -> {
            }, late::release);
            settings.setEnabled(Setting.GLOBAL_MUTE, true);
            assertNull(payloads.poll(2, SECONDS));
            assertEquals(0, connections("quiet%"));

            quiet.observe(true, START.plusSeconds(61));
            assertTrue(resyncs.tryAcquire(10, SECONDS));
            assertTrue(late.tryAcquire(10, SECONDS));
            settings.clear(Setting.GLOBAL_MUTE);
            assertEquals("globalmute", payloads.poll(10, SECONDS));
        }
    }

    private void awaitConnections(String applications, int expected) throws InterruptedException {
        for (int attempt = 0; attempt < 100 && connections(applications) != expected; attempt++) {
            Thread.sleep(100);
        }
        assertEquals(expected, connections(applications));
    }

    private int connections(String applications) {
        return db.queryOne("SELECT COUNT(*)::int FROM pg_stat_activity WHERE application_name LIKE ?",
                row -> row.getInt(1), applications).orElseThrow();
    }

    private void listen(String channel) throws InterruptedException {
        db.listen(channel, payloads::add, resyncs::release);
        assertTrue(resyncs.tryAcquire(10, SECONDS));
    }
}
