package com.bitaspire.pal.storage;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which JDBC driver backs a database, and where to fetch it from.
 *
 * <p>Neither the backend nor the proxy ships a driver inside its jar, so both resolve one
 * at runtime and both need the same four facts about it. They keyed that off their own
 * enums and each carried its own copy of the table, which meant a version bump had to be
 * remembered twice.
 *
 * <p>The lookup is by name rather than by type because the two sides do not agree on the
 * enum: a backend also accepts {@code CUSTOM}, which no driver here can serve.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum JdbcDriver {

    SQLITE("org.sqlite.JDBC", "org.xerial", "sqlite-jdbc", "3.53.1.0"),
    MYSQL("com.mysql.cj.jdbc.Driver", "com.mysql", "mysql-connector-j", "8.0.33"),
    MARIADB("org.mariadb.jdbc.Driver", "org.mariadb.jdbc", "mariadb-java-client", "3.3.3"),
    POSTGRESQL("org.postgresql.Driver", "org.postgresql", "postgresql", "42.7.3");

    @NotNull private final String driverClass;
    @NotNull private final String groupId;
    @NotNull private final String artifactId;
    @NotNull private final String version;

    /** {@code groupId:artifactId:version}, the way an error message asks for it. */
    @NotNull
    public String getCoordinates() {
        return groupId + ':' + artifactId + ':' + version;
    }

    /** Null when nothing here can serve that name, which is how {@code CUSTOM} arrives. */
    @Nullable
    public static JdbcDriver from(@Nullable String name) {
        if (name == null) return null;

        try {
            return valueOf(name.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Whether the driver class is already reachable, without loading anything new. */
    public boolean isRegistered() {
        try {
            Class.forName(driverClass);
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }
}
