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

        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 0, 100, 20, 1));
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 0, 100, 19.5, 4));
        servers.occupancy(Map.of("lobby-1", 4));
        servers.heartbeat(lobby, new ServerStatus(ServerState.LOBBY, 3, 100, 19.5, 4));
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.heartbeat(lobby, new ServerStatus(ServerState.INGAME, 3, 100, 20, 1));
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        servers.delete("lobby-1");
        assertEquals("lobby-1", payloads.poll(10, SECONDS));
        assertNull(payloads.poll(1, SECONDS));
    }

    private void listen(String channel) throws InterruptedException {
        db.listen(channel, payloads::add, resyncs::release);
        assertTrue(resyncs.tryAcquire(10, SECONDS));
    }
}
