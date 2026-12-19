package com.bitaspire.pal;

import com.bitaspire.pal.storage.StorageType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.io.File;

/** Data only. Each platform loads it its own way. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class StorageSettings {

    @NotNull private final StorageType type;
    @NotNull private final String tablePrefix;
    @NotNull private final File sqliteFile;
    @NotNull private final String host;
    private final int port;
    @NotNull private final String database;
    @NotNull private final String username;
    @NotNull private final String password;
    private final boolean ssl;

    @NotNull
    public String table(@NotNull String name) {
        return tablePrefix + name;
    }

    @NotNull
    static String sanitizePrefix(String prefix) {
        return prefix == null || prefix.trim().isEmpty()
                ? "pal_"
                : prefix.replaceAll("[^A-Za-z0-9_]", "_");
    }

    static int defaultPort(StorageType type) {
        return type == StorageType.POSTGRESQL ? 5432 : 3306;
    }
}
