package me.blockcraft.common.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

public final class Database implements Sql, AutoCloseable {

    /** unique_violation in a catalog table and duplicate_table. */
    private static final Set<String> CONCURRENT_DDL = Set.of("23505", "42P07");

    /**
     * Hikari pings a connection idle for longer than this before lending it, one more round trip per query on a quiet
     * server; the keepalive already checks idle connections in the background.
     */
    private static final Duration UNCHECKED_IDLE = Duration.ofSeconds(30);
    private static final Duration KEEPALIVE = Duration.ofSeconds(60);

    private final HikariDataSource dataSource;
    private boolean migrated;

    private Database(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static Database connect(DatabaseConfig config, String poolName) {
        // Each pool reads this when it is created. The proxy relocates Hikari, so the name follows its package.
        System.setProperty(HikariConfig.class.getPackageName() + ".aliveBypassWindowMs", Long.toString(UNCHECKED_IDLE.toMillis()));
        var hikari = new HikariConfig();
        hikari.setPoolName(poolName);
        hikari.setJdbcUrl(config.jdbcUrl());
        // DriverManager cannot see drivers on a plugin classloader, so name the class explicitly.
        hikari.setDriverClassName("org.postgresql.Driver");
        hikari.setUsername(config.username());
        hikari.setPassword(config.password());
        hikari.setMaximumPoolSize(config.poolSize());
        hikari.setMinimumIdle(1);
        hikari.setKeepaliveTime(KEEPALIVE.toMillis());
        hikari.setConnectionTimeout(config.connectionTimeout().toMillis());
        hikari.addDataSourceProperty("sslmode", config.sslMode());
        hikari.addDataSourceProperty("reWriteBatchedInserts", "true");
        return new Database(new HikariDataSource(hikari));
    }

    /**
     * Runs {@code ddl} such as {@code CREATE TABLE IF NOT EXISTS}. When two servers create the same table at once,
     * PostgreSQL fails the second with a duplicate in its catalog despite {@code IF NOT EXISTS}; by then the first has
     * committed, so running it again succeeds.
     */
    public void execute(String ddl) {
        try {
            update(ddl);
        } catch (DatabaseException e) {
            if (!(e.getCause() instanceof SQLException sql && CONCURRENT_DDL.contains(sql.getSQLState()))) {
                throw e;
            }
            update(ddl);
        }
    }

    /** Brings the shared {@code bc_*} tables up to date; the runtime plugin calls it once before any repository runs. */
    public synchronized void migrate() {
        if (migrated) {
            return;
        }
        transaction(sql -> {
            Migrations.apply(sql, SharedSchema.MIGRATIONS);
            return null;
        });
        migrated = true;
    }

    /** Commits when {@code work} returns and rolls back when it throws, whatever it throws. */
    public <T> T transaction(Function<Sql, T> work) {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(new Session(connection));
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error e) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    e.addSuppressed(rollback);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("transaction", e);
        }
    }

    @Override
    public int update(String sql, Object... params) {
        return connected(sql, session -> session.update(sql, params));
    }

    @Override
    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params) {
        return connected(sql, session -> session.queryOne(sql, mapper, params));
    }

    @Override
    public <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
        return connected(sql, session -> session.queryList(sql, mapper, params));
    }

    /** Outside a transaction the driver still sends the rows with one sync, which PostgreSQL runs as one transaction. */
    @Override
    public void batch(String sql, List<Object[]> rows) {
        connected(sql, session -> {
            session.batch(sql, rows);
            return null;
        });
    }

    private <T> T connected(String sql, Function<Sql, T> work) {
        try (var connection = dataSource.getConnection()) {
            return work.apply(new Session(connection));
        } catch (SQLException e) {
            throw new DatabaseException(sql, e);
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }

    private record Session(Connection connection) implements Sql {

        @Override
        public int update(String sql, Object... params) {
            try (var statement = prepare(sql, params)) {
                return statement.executeUpdate();
            } catch (SQLException e) {
                throw new DatabaseException(sql, e);
            }
        }

        @Override
        public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params) {
            try (var statement = prepare(sql, params); var rows = statement.executeQuery()) {
                return rows.next() ? Optional.ofNullable(mapper.map(rows)) : Optional.empty();
            } catch (SQLException e) {
                throw new DatabaseException(sql, e);
            }
        }

        @Override
        public <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
            try (var statement = prepare(sql, params); var rows = statement.executeQuery()) {
                var result = new ArrayList<T>();
                while (rows.next()) {
                    result.add(mapper.map(rows));
                }
                return result;
            } catch (SQLException e) {
                throw new DatabaseException(sql, e);
            }
        }

        @Override
        public void batch(String sql, List<Object[]> rows) {
            if (rows.isEmpty()) {
                return;
            }
            try (var statement = connection.prepareStatement(sql)) {
                for (var row : rows) {
                    bind(statement, row);
                    statement.addBatch();
                }
                statement.executeBatch();
            } catch (SQLException e) {
                throw new DatabaseException(sql, e);
            }
        }

        private PreparedStatement prepare(String sql, Object... params) throws SQLException {
            PreparedStatement statement = connection.prepareStatement(sql);
            try {
                bind(statement, params);
                return statement;
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    statement.close();
                } catch (SQLException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw failure;
            }
        }

        private void bind(PreparedStatement statement, Object... params) throws SQLException {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
        }
    }
}
