package com.bitaspire.pal.migration;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class MigrationResult {

    private final boolean successful;
    private final int accounts;
    private final int sessions;
    private final int skipped;
    private final int failed;

    @NotNull
    private final String message;

    @NotNull
    public static MigrationResult success(int accounts, int sessions, int skipped, int failed, @NotNull String message) {
        return new MigrationResult(true, accounts, sessions, skipped, failed, message);
    }

    @NotNull
    public static MigrationResult failure(@NotNull String message) {
        return new MigrationResult(false, 0, 0, 0, 0, message);
    }
}
