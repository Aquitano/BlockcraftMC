package me.blockcraft.common.db;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Statements with {@code ?} parameters, each on its own through {@link Database} or together in a
 * {@link Database#transaction}. Compare a {@code citext} column with {@code ?::citext}: the driver binds a string as
 * {@code varchar}, and {@code citext = varchar} falls back to case-sensitive {@code text} equality.
 */
public interface Sql {

    /**
     * PostgreSQL's order for uuids, which {@link UUID#compareTo} does not follow. A write to several players' rows
     * takes its row locks in this order, so two servers writing overlapping players never wait on each other in a cycle.
     */
    Comparator<UUID> LOCK_ORDER = Comparator.comparing(UUID::getMostSignificantBits, Long::compareUnsigned)
            .thenComparing(UUID::getLeastSignificantBits, Long::compareUnsigned);

    /** A parameter that binds as {@code uuid[]}, for {@code = ANY(?)}. */
    record UuidArray(Collection<UUID> values) {
    }

    /** A parameter that binds as {@code text[]}, for {@code <> ALL(?)}. */
    record TextArray(Collection<String> values) {
    }

    int update(String sql, Object... params);

    <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params);

    <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params);

    /** Runs {@code sql} once per row of parameters in one round trip, all rows or none. */
    void batch(String sql, List<Object[]> rows);
}
