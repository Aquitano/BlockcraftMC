package me.blockcraft.common.db;

import org.junit.Assume;
import org.junit.rules.ExternalResource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

/**
 * A fresh {@code bc_test_*} database per test on the PostgreSQL named by {@code BLOCKCRAFT_TEST_DB_PORT}, dropped
 * afterwards; without the variable the test is skipped. Nothing is migrated until the test calls {@link Database#migrate}.
 */
public final class TestDatabase extends ExternalResource {

    private static final String HOST = "127.0.0.1";
    private static final String USER = "postgres";

    private int port;
    private String password;
    private String name;
    private Database db;

    @Override
    protected void before() throws SQLException {
        String configuredPort = System.getenv("BLOCKCRAFT_TEST_DB_PORT");
        Assume.assumeTrue("Set BLOCKCRAFT_TEST_DB_PORT to run PostgreSQL integration tests", configuredPort != null);
        port = Integer.parseInt(configuredPort);
        password = System.getenv().getOrDefault("BLOCKCRAFT_TEST_DB_PASSWORD", "blockcraft-test");
        name = "bc_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = open("postgres"); var sql = connection.createStatement()) {
            sql.executeUpdate("CREATE DATABASE " + name);
        }
        db = connect("test");
    }

    @Override
    protected void after() {
        if (db != null) {
            db.close();
        }
        if (name != null) {
            try (var connection = open("postgres"); var sql = connection.createStatement()) {
                sql.executeUpdate("DROP DATABASE " + name + " WITH (FORCE)");
            } catch (SQLException e) {
                throw new IllegalStateException("Could not drop " + name, e);
            }
        }
    }

    public Database db() {
        return db;
    }

    /** Another pool on the same database, as a second server would open; the caller closes it. */
    public Database connect(String poolName) {
        return connect(poolName, 4);
    }

    public Database connect(String poolName, int poolSize) {
        return connect(poolName, poolSize, new QuietMode(Duration.ZERO));
    }

    public Database connect(String poolName, QuietMode quiet) {
        return connect(poolName, 4, quiet);
    }

    private Database connect(String poolName, int poolSize, QuietMode quiet) {
        var config = new DatabaseConfig(HOST, port, name, USER, password, "prefer", poolSize, Duration.ofSeconds(30));
        return Database.connect(config, poolName, quiet);
    }

    private Connection open(String database) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + HOST + ":" + port + "/" + database, USER, password);
    }
}
