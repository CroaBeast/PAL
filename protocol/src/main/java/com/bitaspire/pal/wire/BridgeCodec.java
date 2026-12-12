package com.bitaspire.pal.wire;

import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.identity.IdentityType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * The signed frame the backend and the proxy exchange over Redis or the database.
 *
 * <pre>1|session|uuid|name|sessionId|source|TYPE|TRUST|authAt|expiresAt|addrHash|server|issuedAt|HMAC
 * 1|delete|uuid|issuedAt|HMAC</pre>
 *
 * <p>Every free-text field is base64 so a value can never introduce a separator, and
 * {@code -} stands for absent.
 *
 * <p>This does not go through {@link MessageSigner}, on purpose: that one encodes with the
 * standard base64 alphabet and this frame has always used the url-safe one without
 * padding. Routing it through the shared signer would re-encode every signature and no
 * proxy already deployed would accept the result.
 *
 * <p>Both sides used to carry their own copy of this, and they had drifted: one of them
 * dropped {@code server} when reading it back and could not decode a delete at all.
 */
public final class BridgeCodec {

    private static final String HMAC = "HmacSHA256";
    private static final String NULL = "-";
    private static final String VERSION = "1";

    private static final int SESSION_PARTS = 13;
    private static final int DELETE_PARTS = 4;

    private final String secret;
    private final boolean requireSecret;
    private final long skewMillis;

    /**
     * @param requireSecret whether an unset or default secret makes a frame unreadable
     * @param skewMillis    how far ahead an {@code issuedAt} may be before the frame is
     *                      refused; zero disables the check, which is what a side that
     *                      never validated it passes to keep behaving as it did
     */
    public BridgeCodec(@NotNull String secret, boolean requireSecret, long skewMillis) {
        this.secret = secret;
        this.requireSecret = requireSecret;
        this.skewMillis = Math.max(0L, skewMillis);
    }

    @NotNull
    public String encodeSession(@NotNull BridgePayload payload) {
        String frame = join(
                VERSION,
                "session",
                payload.getUniqueId().toString(),
                text(payload.getName()),
                text(payload.getSessionId()),
                text(payload.getSource()),
                payload.getIdentityType().name(),
                payload.getIdentityTrust().name(),
                String.valueOf(payload.getAuthenticatedAtMillis()),
                String.valueOf(payload.getExpiresAtMillis()),
                text(payload.getAddressHash()),
                text(payload.getSourceServer()),
                String.valueOf(System.currentTimeMillis())
        );

        return frame + "|" + sign(frame);
    }

    @NotNull
    public String encodeDelete(@NotNull UUID uniqueId) {
        String frame = join(VERSION, "delete", uniqueId.toString(), String.valueOf(System.currentTimeMillis()));
        return frame + "|" + sign(frame);
    }

    @NotNull
    public Optional<Message> decode(@Nullable String wire) {
        if (wire == null || wire.trim().isEmpty()) return Optional.empty();

        int separator = wire.lastIndexOf('|');
        if (separator < 0) return Optional.empty();

        String frame = wire.substring(0, separator);
        if (!isValid(frame, wire.substring(separator + 1))) return Optional.empty();

        String[] parts = frame.split("\\|", -1);
        if (parts.length < DELETE_PARTS || !VERSION.equals(parts[0])) return Optional.empty();

        if ("delete".equals(parts[1])) {
            try {
                return Optional.of(Message.delete(UUID.fromString(parts[2])));
            } catch (IllegalArgumentException ignored) {
                return Optional.empty();
            }
        }

        if (!"session".equals(parts[1]) || parts.length < SESSION_PARTS) return Optional.empty();

        try {
            return Optional.of(Message.session(BridgePayload.builder()
                    .uniqueId(UUID.fromString(parts[2]))
                    .name(untext(parts[3], ""))
                    .sessionId(untext(parts[4], ""))
                    .source(untext(parts[5], null))
                    .identityType(identityType(parts[6]))
                    .identityTrust(identityTrust(parts[7]))
                    .authenticatedAtMillis(number(parts[8]))
                    .expiresAtMillis(number(parts[9]))
                    .addressHash(untext(parts[10], null))
                    .sourceServer(untext(parts[11], null))
                    .build()));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    /**
     * As {@link #decode}, but only a session, and only one that has not expired.
     *
     * <p>The expiry is read from the frame rather than trusted from the caller: a payload
     * can outlive its own TTL in a store that never evicted it.
     */
    @NotNull
    public Optional<BridgePayload> decodeSession(@Nullable String wire) {
        return decode(wire)
                .filter(message -> message.getType() == Message.Type.SESSION)
                .map(Message::getPayload)
                .filter(payload -> {
                    long expires = payload.getExpiresAtMillis();
                    return expires <= 0L || expires > System.currentTimeMillis();
                });
    }

    private boolean isValid(@NotNull String frame, @NotNull String signature) {
        String trimmed = secret.trim();
        if (requireSecret && (trimmed.isEmpty() || "change-me".equalsIgnoreCase(trimmed))) return false;
        if (trimmed.isEmpty()) return !requireSecret;

        byte[] expected = sign(frame).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))) return false;

        if (skewMillis <= 0L) return true;

        String[] parts = frame.split("\\|", -1);
        long issuedAt = number(parts[parts.length - 1]);
        return issuedAt <= 0L || issuedAt <= System.currentTimeMillis() + skewMillis;
    }

    @NotNull
    private String sign(@NotNull String frame) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(frame.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not sign PAL bridge payload", exception);
        }
    }

    @NotNull
    private static String join(@NotNull String... parts) {
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (builder.length() > 0) builder.append('|');
            builder.append(part == null ? NULL : part);
        }
        return builder.toString();
    }

    @NotNull
    private static String text(@Nullable String value) {
        return value == null
                ? NULL
                : Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    @Nullable
    private static String untext(@NotNull String value, @Nullable String fallback) {
        return NULL.equals(value)
                ? fallback
                : new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static long number(@NotNull String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    @NotNull
    private static IdentityType identityType(@NotNull String value) {
        try {
            return IdentityType.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return IdentityType.UNKNOWN;
        }
    }

    @NotNull
    private static IdentityTrust identityTrust(@NotNull String value) {
        try {
            return IdentityTrust.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return IdentityTrust.UNVERIFIED;
        }
    }

    /** Either a session was published or one was revoked. */
    @Getter
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Message {

        @NotNull
        private final Type type;

        @Nullable
        private final BridgePayload payload;

        @NotNull
        private final UUID uniqueId;

        @NotNull
        static Message session(@NotNull BridgePayload payload) {
            return new Message(Type.SESSION, payload, payload.getUniqueId());
        }

        @NotNull
        static Message delete(@NotNull UUID uniqueId) {
            return new Message(Type.DELETE, null, uniqueId);
        }

        public enum Type {
            SESSION,
            DELETE
        }
    }
}
