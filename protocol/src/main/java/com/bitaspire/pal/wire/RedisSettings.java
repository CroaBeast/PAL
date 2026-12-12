package com.bitaspire.pal.wire;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;

/**
 * A {@code redis://} URI, split into what a connection needs.
 *
 * <p>Backend and proxy both talk to the same Redis with the same URI out of the same
 * config key, so they parse it here rather than each keeping its own copy.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class RedisSettings {

    @NotNull
    private final String host;
    private final int port;
    private final int database;

    @Nullable
    private final String password;

    @NotNull
    public static RedisSettings from(@NotNull String uri) {
        URI parsed = URI.create(uri);
        String host = parsed.getHost() == null ? "localhost" : parsed.getHost();
        int port = parsed.getPort() < 0 ? 6379 : parsed.getPort();
        int database = 0;

        String path = parsed.getPath();
        if (path != null && path.length() > 1) {
            try {
                database = Math.max(0, Integer.parseInt(path.substring(1)));
            } catch (NumberFormatException ignored) {
                database = 0;
            }
        }

        String password = null;
        String userInfo = parsed.getUserInfo();
        if (userInfo != null && !userInfo.trim().isEmpty()) {
            int colon = userInfo.indexOf(':');
            password = colon < 0 ? userInfo : userInfo.substring(colon + 1);
        }

        return new RedisSettings(host, port, database, password);
    }
}
