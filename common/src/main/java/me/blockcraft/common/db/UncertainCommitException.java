package me.blockcraft.common.db;

import java.sql.SQLException;

/** The commit itself failed, so the database may have stored the transaction or not. */
public final class UncertainCommitException extends DatabaseException {

    UncertainCommitException(SQLException cause) {
        super("commit", cause);
    }
}
