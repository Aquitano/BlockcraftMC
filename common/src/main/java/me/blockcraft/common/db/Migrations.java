package me.blockcraft.common.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Applies the migrations a database has not recorded yet, all in one transaction under a transaction-scoped advisory
 * lock, so servers starting at the same moment take turns and a failure leaves nothing behind. The lock ends with the
 * transaction, which keeps it working behind a transaction-mode connection pooler.
 */
public final class Migrations {

    private Migrations() {
    }

    public static void apply(Connection connection, List<Migration> migrations) throws SQLException {
        requireOrdered(migrations);
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT pg_advisory_xact_lock(hashtext('bc_schema_migrations'))");
                statement.executeUpdate("CREATE TABLE IF NOT EXISTS bc_schema_migrations (version INT PRIMARY KEY, "
                        + "checksum CHAR(64) NOT NULL, applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            }
            for (var migration : migrations) {
                if (!isApplied(connection, migration)) {
                    run(connection, migration);
                }
            }
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            try {
                connection.rollback();
            } catch (SQLException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private static void requireOrdered(List<Migration> migrations) {
        int previous = 0;
        for (var migration : migrations) {
            if (migration.version() <= previous) {
                throw new IllegalArgumentException("Migrations must be ordered and unique");
            }
            previous = migration.version();
        }
    }

    private static boolean isApplied(Connection connection, Migration migration) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT checksum FROM bc_schema_migrations WHERE version = ?")) {
            statement.setInt(1, migration.version());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return false;
                }
                if (!rows.getString(1).equals(migration.checksum())) {
                    throw new SQLException("Deployed migration changed: " + migration.version());
                }
                return true;
            }
        }
    }

    private static void run(Connection connection, Migration migration) throws SQLException {
        for (var sql : migration.statements()) {
            try (var statement = connection.createStatement()) {
                statement.executeUpdate(sql);
            }
        }
        try (var statement = connection.prepareStatement("INSERT INTO bc_schema_migrations (version, checksum) VALUES (?, ?)")) {
            statement.setInt(1, migration.version());
            statement.setString(2, migration.checksum());
            statement.executeUpdate();
        }
    }
}
