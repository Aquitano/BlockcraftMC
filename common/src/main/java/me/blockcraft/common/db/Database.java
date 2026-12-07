package me.blockcraft.common.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.postgresql.Driver;
import org.postgresql.ssl.DefaultJavaSSLFactory;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Database implements Sql, AutoCloseable {

    /**
     * Hikari pings a connection idle for longer than this before lending it, one more round trip per query on a quiet
     * server. A connection that died while idle fails that ping and is replaced.
     */
    private static final Duration UNCHECKED_IDLE = Duration.ofSeconds(30);
    /**
     * Idle connections close after this, so the pool is empty a minute or two after the last query: Neon suspends a
     * compute only after five minutes without a statement or a new login, and every keepalive ping is one.
     */
    private static final Duration IDLE_TIMEOUT = Duration.ofSeconds(60);
    /** A query on a connection that died without a word fails after this, instead of waiting for TCP to give up. */
    private static final Duration QUERY_DEADLINE = Duration.ofSeconds(60);
    /** How long a starting server keeps trying to reach the database before it gives up and shuts down. */
    private static final Duration FIRST_CONNECTION = Duration.ofSeconds(60);

    private final HikariDataSource dataSource;
    private final QuietMode quiet;
    private boolean migrated;
    private NotificationListener listener;

    private Database(HikariDataSource dataSource, QuietMode quiet) {
        this.dataSource = dataSource;
        this.quiet = quiet;
    }

    /** {@code quiet} tells when this process has no players, so the notification connection may close. */
    public static Database connect(DatabaseConfig config, String poolName, QuietMode quiet) {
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
        hikari.setMinimumIdle(0);
        hikari.setIdleTimeout(IDLE_TIMEOUT.toMillis());
        hikari.setKeepaliveTime(0);
        hikari.setConnectionTimeout(config.connectionTimeout().toMillis());
        hikari.setInitializationFailTimeout(FIRST_CONNECTION.toMillis());
        hikari.addDataSourceProperty("sslmode", config.sslMode());
        if (config.sslMode().startsWith("verify-")) {
            // pgjdbc's own factory wants a root.crt file, while a hosted database's certificate chains to a root the
            // JVM already trusts.
            hikari.addDataSourceProperty("sslfactory", DefaultJavaSSLFactory.class.getName());
        }
        hikari.addDataSourceProperty("reWriteBatchedInserts", "true");
        hikari.addDataSourceProperty("socketTimeout", Long.toString(QUERY_DEADLINE.toSeconds()));
        hikari.addDataSourceProperty("ApplicationName", poolName);
        return new Database(new HikariDataSource(hikari), quiet);
    }

    /**
     * Calls {@code onNotify} with the payload of every {@code NOTIFY} on {@code channel}, and {@code resync} once the
     * channel is listened to and again after every reconnect, as notifications sent in between are lost. While the
     * process is quiet nothing is listened to, and waking up is such a reconnect. Both run on the listener's thread,
     * one at a time, so a slow callback delays the others.
     */
    public synchronized void listen(String channel, Consumer<String> onNotify, Runnable resync) {
        if (listener == null) {
            String name = dataSource.getPoolName() + " listener";
            listener = new NotificationListener(this::openUnpooled, quiet::quiet, LoggerFactory.getLogger(name), name);
        }
        listener.subscribe(channel, onNotify, resync);
    }

    /** Whether this process is quiet; timers that use the database skip their work while it is. */
    public QuietMode quiet() {
        return quiet;
    }

    private Connection openUnpooled() throws SQLException {
        var properties = new Properties();
        properties.putAll(dataSource.getDataSourceProperties());
        properties.setProperty("user", dataSource.getUsername());
        properties.setProperty("password", dataSource.getPassword());
        properties.setProperty("connectTimeout", Long.toString(Duration.ofMillis(dataSource.getConnectionTimeout()).toSeconds()));
        properties.setProperty("socketTimeout", Long.toString(NotificationListener.READ_TIMEOUT.toSeconds()));
        properties.setProperty("ApplicationName", dataSource.getPoolName() + " listener");
        return new Driver().connect(dataSource.getJdbcUrl(), properties);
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

    /**
     * Commits when {@code work} returns and rolls back when it throws, whatever it throws. A failed commit throws
     * {@link UncertainCommitException}, as the database may have committed before the answer was lost; any other
     * failure stored nothing.
     */
    public <T> T transaction(Function<Sql, T> work) {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(new Session(connection));
                try {
                    connection.commit();
                } catch (SQLException e) {
                    throw new UncertainCommitException(e);
                }
                return result;
            } catch (RuntimeException | Error e) {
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

    /**
     * Runs {@code work} on one connection whose every read waits at most {@code readLimit} for the database's answer.
     * A read past it fails, and the pool drops that connection; the wait for a free connection keeps its own limit.
     */
    public <T> T bounded(Duration readLimit, Function<Sql, T> work) {
        try (var connection = dataSource.getConnection()) {
            connection.setNetworkTimeout(Runnable::run, Math.toIntExact(readLimit.toMillis()));
            return work.apply(new Session(connection));
        } catch (SQLException e) {
            throw new DatabaseException("bounded read", e);
        }
    }

    private <T> T connected(String sql, Function<Sql, T> work) {
        try (var connection = dataSource.getConnection()) {
            return work.apply(new Session(connection));
        } catch (SQLException e) {
            throw new DatabaseException(sql, e);
        }
    }

    @Override
    public synchronized void close() {
        if (listener != null) {
            listener.close();
        }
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
                if (params[i] instanceof UuidArray(var values)) {
                    statement.setArray(i + 1, connection.createArrayOf("uuid", values.toArray()));
                } else if (params[i] instanceof TextArray(var values)) {
                    statement.setArray(i + 1, connection.createArrayOf("text", values.toArray()));
                } else {
                    statement.setObject(i + 1, params[i]);
                }
            }
        }
    }
}
