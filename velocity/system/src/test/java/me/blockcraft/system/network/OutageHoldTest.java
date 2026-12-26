package me.blockcraft.system.network;

import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public class OutageHoldTest {

    private static final ServerRecord LOBBY = server("lobby-1", "lobby");
    private static final ServerRecord GAME = server("quicksg-1", "quicksg");
    private static final ServerRecord NEW = server("quicksg-2", "quicksg");

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final OutageHold hold = new OutageHold(Duration.ofSeconds(20), () -> now);

    @Test
    public void afterAFailedReadStaleServersStayListedUntilTheirHeartbeatsHadTimeToResume() {
        assertEquals(List.of(LOBBY, GAME), hold.list(List.of(LOBBY, GAME), Set.of(), Set::of));
        assertEquals(List.of(LOBBY), hold.list(List.of(LOBBY), Set.of(), () -> Set.of("lobby-1", "quicksg-1")));

        hold.list(List.of(LOBBY, GAME), Set.of(), Set::of);
        hold.readFailed();
        now = now.plusSeconds(30);
        assertEquals(List.of(NEW, LOBBY), hold.list(List.of(NEW), Set.of(), () -> Set.of("lobby-1", "quicksg-2")));

        now = now.plusSeconds(19);
        assertEquals(List.of(NEW, LOBBY), hold.list(List.of(NEW), Set.of(), () -> Set.of("lobby-1", "quicksg-2")));

        now = now.plusSeconds(1);
        assertEquals(List.of(NEW), hold.list(List.of(NEW), Set.of(), () -> Set.of("lobby-1", "quicksg-2")));
    }

    private static ServerRecord server(String name, String group) {
        return new ServerRecord(new ServerIdentity(name, group, name, 25565), new ServerStatus(ServerState.LOBBY, 0, 20, 20, 5), 0);
    }
}
