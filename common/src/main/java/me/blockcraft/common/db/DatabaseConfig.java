package me.blockcraft.common.db;

import me.blockcraft.common.config.StrictConfig;

import java.time.Duration;

/**
 * The {@code database} section of a config.yml; {@code BLOCKCRAFT_DB_*} environment variables override it.
 * {@code sslMode} is PostgreSQL's {@code sslmode}: {@code prefer} for the local database, {@code verify-full} for a
 * hosted one.
 */
public record DatabaseConfig(String host, int port, String database, String username, String password, String sslMode,
                             int poolSize, Duration connectionTimeout) {

    public static DatabaseConfig fromYaml(StrictConfig section) {
        return new DatabaseConfig(
                env("HOST", section.text("host")),
                Integer.parseInt(env("PORT", section.text("port"))),
                env("NAME", section.text("database")),
                env("USER", section.text("username")),
                env("PASSWORD", section.text("password")),
                env("SSL_MODE", section.text("ssl-mode")),
                section.integer("pool-size"),
                Duration.ofSeconds(section.integer("connection-timeout-seconds"))
        );
    }

    public String jdbcUrl() {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }

    @Override
    public String toString() {
        return "DatabaseConfig[" + username + "@" + host + ":" + port + "/" + database + ", sslMode=" + sslMode
                + ", poolSize=" + poolSize + ", connectionTimeout=" + connectionTimeout + ", password=<redacted>]";
    }

    private static String env(String key, String fallback) {
        String value = System.getenv("BLOCKCRAFT_DB_" + key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
