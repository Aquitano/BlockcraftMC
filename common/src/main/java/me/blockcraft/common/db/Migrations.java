package me.blockcraft.common.db;

import java.util.List;

/**
 * Applies the migrations a database has not recorded yet inside the caller's transaction, under a transaction-scoped
 * advisory lock, so servers starting at the same moment take turns and a failure leaves nothing behind. The lock ends
 * with the transaction, which keeps it working behind a transaction-mode connection pooler.
 */
final class Migrations {

    private Migrations() {
    }

    static void apply(Sql sql, List<Migration> migrations) {
        requireOrdered(migrations);
        sql.queryOne("SELECT pg_advisory_xact_lock(hashtext('bc_schema_migrations'))", row -> true);
        sql.update("CREATE TABLE IF NOT EXISTS bc_schema_migrations (version INT PRIMARY KEY, "
                + "checksum CHAR(64) NOT NULL, applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        for (var migration : migrations) {
            var applied = sql.queryOne("SELECT checksum FROM bc_schema_migrations WHERE version = ?",
                    row -> row.getString(1), migration.version());
            if (applied.isEmpty()) {
                migration.statements().forEach(sql::update);
                sql.update("INSERT INTO bc_schema_migrations (version, checksum) VALUES (?, ?)", migration.version(), migration.checksum());
            } else if (!applied.get().equals(migration.checksum())) {
                throw new IllegalStateException("Deployed migration changed: " + migration.version());
            }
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
}
