package com.bitaspire.pal.session;

import com.bitaspire.pal.auth.AuthSource;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

@Getter
@AllArgsConstructor
public final class AuthSession {

    @NotNull
    private final UUID uniqueId;

    @NotNull
    private final String name;

    @NotNull
    private final String sessionId;

    @NotNull
    private final AuthSource source;

    @Nullable
    private final InetAddress address;

    @Nullable
    private final String addressHash;

    @NotNull
    private final Instant authenticatedAt;

    @Nullable
    private final Instant expiresAt;

    public boolean isExpired(long nowMillis) {
        return expiresAt != null && expiresAt.toEpochMilli() <= nowMillis;
    }
}
