package me.blockcraft.common.db;

import java.sql.SQLException;

public sealed class DatabaseException extends RuntimeException permits UncertainCommitException {

    DatabaseException(String sql, SQLException cause) {
        super("SQL failed: " + sql, cause);
    }
}
