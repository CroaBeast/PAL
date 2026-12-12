package com.bitaspire.pal.wire;

import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.identity.IdentityType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A bridge session as it travels, with no side's own session type in it.
 *
 * <p>The backend keeps sessions as {@code BridgeSession} and the proxy as its own
 * {@code AuthSession}: different shapes, one on {@code Instant} and one on millis. Both
 * map to this so {@link BridgeCodec} is written once instead of once per side.
 *
 * <p>Times are epoch millis, and zero means absent, which is what the frame carries.
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class BridgePayload {

    @NotNull
    private final UUID uniqueId;

    @NotNull
    private final String name;

    @NotNull
    private final String sessionId;

    /** How they authenticated. A plain name because the two sides do not share the enum. */
    @Nullable
    private final String source;

    @NotNull
    private final IdentityType identityType;

    @NotNull
    private final IdentityTrust identityTrust;

    private final long authenticatedAtMillis;

    /** Zero when the session does not expire on its own. */
    private final long expiresAtMillis;

    @Nullable
    private final String addressHash;

    /** The backend that authenticated them, as the proxy names its servers. */
    @Nullable
    private final String sourceServer;
}
