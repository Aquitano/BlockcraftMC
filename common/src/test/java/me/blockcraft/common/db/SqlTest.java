package me.blockcraft.common.db;

import org.junit.Test;

import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;

public class SqlTest {

    @Test
    public void locksGoInPostgresUuidOrder() {
        var ordered = Stream.of("00000000-0000-0000-0000-000000000001", "00000000-0000-0000-8000-000000000000",
                "7fffffff-0000-0000-0000-000000000000", "80000000-0000-0000-0000-000000000000").map(UUID::fromString).toList();

        assertEquals(ordered, ordered.reversed().stream().sorted(Sql.LOCK_ORDER).toList());
    }
}
