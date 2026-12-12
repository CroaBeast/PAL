package com.bitaspire.pal;

import com.bitaspire.pal.auth.AuthSource;
import com.bitaspire.pal.bridge.BridgeSession;
import com.bitaspire.pal.wire.BridgeCodec;
import com.bitaspire.pal.wire.BridgePayload;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The backend's half of the bridge frame: {@link BridgeSession} in, {@link BridgePayload} out.
 *
 * <p>The frame itself lives in {@link BridgeCodec}, shared with the proxy. Skew is passed
 * as zero because this side has never validated it, and turning that on is a config
 * change rather than a side effect of sharing the codec.
 */
final class BridgeSessionWire {

    private static final long NO_SKEW_CHECK = 0L;

    private final BridgeCodec codec;

    BridgeSessionWire(@NotNull String secret, boolean requireSecret) {
        this.codec = new BridgeCodec(secret, requireSecret, NO_SKEW_CHECK);
    }

    @NotNull
    String encode(@NotNull BridgeSession session, @Nullable String sourceServer) {
        return codec.encodeSession(BridgePayload.builder()
                .uniqueId(session.getUniqueId())
                .name(session.getName())
                .sessionId(session.getSessionId())
                .source(session.getSource().name())
                .identityType(session.getIdentityType())
                .identityTrust(session.getIdentityTrust())
                .authenticatedAtMillis(session.getAuthenticatedAt().toEpochMilli())
                .expiresAtMillis(session.getExpiresAt() == null ? 0L : session.getExpiresAt().toEpochMilli())
                .addressHash(session.getAddressHash())
                .sourceServer(sourceServer == null ? session.getSourceServer() : sourceServer)
                .build());
    }

    @NotNull
    String encodeDelete(@NotNull UUID uniqueId) {
        return codec.encodeDelete(uniqueId);
    }

    @NotNull
    Optional<BridgeSession> decodeSession(@Nullable String wire) {
        return codec.decodeSession(wire).map(BridgeSessionWire::toSession);
    }

    /** The uuid a delete frame revokes, empty when the frame is anything else. */
    @NotNull
    Optional<UUID> decodeDelete(@Nullable String wire) {
        return codec.decode(wire)
                .filter(message -> message.getType() == BridgeCodec.Message.Type.DELETE)
                .map(BridgeCodec.Message::getUniqueId);
    }

    @NotNull
    private static BridgeSession toSession(@NotNull BridgePayload payload) {
        long expires = payload.getExpiresAtMillis();

        return BridgeSession.builder()
                .uniqueId(payload.getUniqueId())
                .name(payload.getName())
                .sessionId(payload.getSessionId())
                .source(source(payload.getSource()))
                .identityType(payload.getIdentityType())
                .identityTrust(payload.getIdentityTrust())
                .authenticatedAt(Instant.ofEpochMilli(payload.getAuthenticatedAtMillis()))
                .expiresAt(expires <= 0L ? null : Instant.ofEpochMilli(expires))
                .addressHash(payload.getAddressHash())
                .sourceServer(payload.getSourceServer())
                .build();
    }

    @NotNull
    private static AuthSource source(@Nullable String value) {
        if (value == null) return AuthSource.PREMIUM;

        try {
            return AuthSource.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return AuthSource.PREMIUM;
        }
    }
}
