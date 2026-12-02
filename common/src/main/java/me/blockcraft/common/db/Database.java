package me.blockcraft.common.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class Database implements AutoCloseable {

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
        try (var connection = dataSource.getConnection()) {
            Migrations.apply(connection, SharedSchema.MIGRATIONS);
            migrated = true;
        } catch (SQLException e) {
            throw new DatabaseException("shared schema migration", e);
        }
    }

    @FunctionalInterface
    public interface Transaction<T> {
        T run(Connection connection) throws SQLException;
    }

    /** Commits when {@code work} returns and rolls back when it throws, whatever it throws. */
    public <T> T transaction(Transaction<T> work) {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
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

    public int update(String sql, Object... params) {
        try (Connection connection = dataSource.getConnection()) {
            return update(connection, sql, params);
        } catch (SQLException e) {
            throw new DatabaseException(sql, e);
        }
    }

    /** The same statement on the connection of a {@link #transaction}, so it commits or rolls back with it. */
    public int update(Connection connection, String sql, Object... params) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, params)) {
            return statement.executeUpdate();
        }
    }

    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = prepare(connection, sql, params);
             ResultSet rows = statement.executeQuery()) {
            return rows.next() ? Optional.ofNullable(mapper.map(rows)) : Optional.empty();
        } catch (SQLException e) {
            throw new DatabaseException(sql, e);
        }
    }

    public <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = prepare(connection, sql, params);
             ResultSet rows = statement.executeQuery()) {
            var result = new ArrayList<T>();
            while (rows.next()) {
                result.add(mapper.map(rows));
            }
            return result;
        } catch (SQLException e) {
            throw new DatabaseException(sql, e);
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object... params) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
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

    @Override
    public void close() {
        dataSource.close();
    }
}
