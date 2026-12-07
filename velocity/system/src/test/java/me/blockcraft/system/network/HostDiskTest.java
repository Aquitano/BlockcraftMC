package me.blockcraft.system.network;

import org.junit.Test;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class HostDiskTest {

    @Test
    public void lowSpaceIsRecordedOnceAndOverOnlyAfterItRecovered() {
        var disk = new HostDisk(Path.of("."), 10, null, null);

        assertEquals(Optional.empty(), disk.poll(14));
        assertEquals(Optional.empty(), disk.poll(10));
        assertEquals(Optional.of(Incidents.Kind.DISK_LOW), disk.poll(9));
        assertEquals(Optional.empty(), disk.poll(6));
        assertEquals(Optional.empty(), disk.poll(11));
        assertEquals(Optional.of(Incidents.Kind.DISK_OK), disk.poll(13));
        assertEquals(Optional.empty(), disk.poll(13));
    }
}
