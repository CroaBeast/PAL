package com.bitaspire.pal.proxy.bridge;

import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.proxy.session.AuthSession;
import com.bitaspire.pal.wire.BridgeCodec;
import com.bitaspire.pal.wire.BridgePayload;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * The proxy's half of the bridge frame: {@link AuthSession} in, {@link BridgePayload} out.
 *
 * <p>The frame itself lives in {@link BridgeCodec}, shared with the backend. Skew stays on
 * here, which is what this side has always done.
 */
final class SignedBridgeCodec {

    private final BridgeCodec codec;

    SignedBridgeCodec(@NotNull String secret, boolean requireSecret, long skewMillis) {
        this.codec = new BridgeCodec(secret, requireSecret, skewMillis);
    }

    @NotNull
    String encode(@NotNull AuthSession session) {
        return codec.encodeSession(BridgePayload.builder()
                .uniqueId(session.getUniqueId())
                .name(session.getName())
                .sessionId(session.getSessionId())
                .source(session.getSource())
                .identityType(session.getIdentityType())
                .identityTrust(session.getIdentityTrust())
                .authenticatedAtMillis(session.getAuthenticatedAtMillis())
                .expiresAtMillis(session.getExpiresAtMillis())
                .addressHash(session.getAddressHash())
                .sourceServer(session.getSourceServer())
                .build());
    }

    @NotNull
    String encodeDelete(@NotNull UUID uniqueId) {
        return codec.encodeDelete(uniqueId);
    }

    @NotNull
    Optional<Message> decode(@Nullable String wire) {
        return codec.decode(wire).map(Message::new);
    }

    @NotNull
    private static AuthSession toSession(@NotNull BridgePayload payload) {
        return AuthSession.builder()
                .uniqueId(payload.getUniqueId())
                .name(payload.getName())
                .sessionId(payload.getSessionId())
                .source(payload.getSource())
                .identityType(payload.getIdentityType())
                .identityTrust(payload.getIdentityTrust())
                .verifiedIdentity(payload.getIdentityTrust() != IdentityTrust.UNVERIFIED)
                .authenticatedAtMillis(payload.getAuthenticatedAtMillis())
                .expiresAtMillis(payload.getExpiresAtMillis())
                .addressHash(payload.getAddressHash())
                .sourceServer(payload.getSourceServer())
                .build();
    }

    /** A decoded frame in the proxy's own terms, so callers never touch {@link BridgePayload}. */
    static final class Message {

        private final BridgeCodec.Message delegate;

        private Message(@NotNull BridgeCodec.Message delegate) {
            this.delegate = delegate;
        }

        @NotNull
        Type getType() {
            return delegate.getType() == BridgeCodec.Message.Type.DELETE ? Type.DELETE : Type.SESSION;
        }

        @NotNull
        UUID getUniqueId() {
            return delegate.getUniqueId();
        }

        @Nullable
        AuthSession getSession() {
            BridgePayload payload = delegate.getPayload();
            return payload == null ? null : toSession(payload);
        }

        enum Type {
            SESSION,
            DELETE
        }
    }
}
