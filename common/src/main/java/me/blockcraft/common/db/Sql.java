package me.blockcraft.common.db;

import java.util.List;
import java.util.Optional;

/** Statements with {@code ?} parameters, each on its own through {@link Database} or together in a {@link Database#transaction}. */
public interface Sql {

    int update(String sql, Object... params);

    <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params);

    <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params);

    /** Runs {@code sql} once per row of parameters in one round trip, all rows or none. */
    void batch(String sql, List<Object[]> rows);
}
