package com.bitaspire.pal.wire;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * The one HMAC implementation for everything PAL puts on the wire.
 *
 * <p>It used to be copied per message and per side, which meant a proxy and a backend
 * could drift apart with no test able to notice.
 */
public final class MessageSigner {

    private MessageSigner() {
    }

    /** Rejects a secret that was never configured, so an unset install stays silent instead of trusting anyone. */
    public static boolean hasUsableSecret(@Nullable String secret) {
        if (secret == null) return false;

        String value = secret.trim();
        return !value.isEmpty() && !"change-me".equalsIgnoreCase(value);
    }

    @NotNull
    public static String sign(@NotNull String content, @NotNull String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            // An empty or malformed key cannot initialise a Mac. Callers treat "" as a failed sign.
            return "";
        }
    }

    /** Constant-time, so a wrong signature does not leak how wrong it was. */
    public static boolean matches(@NotNull String content, @NotNull String signature, @NotNull String secret) {
        String expected = sign(content, secret);
        return !expected.isEmpty() && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean withinSkew(long issuedAt, int skewSeconds) {
        return Math.abs(Instant.now().getEpochSecond() - issuedAt) <= Math.max(5, skewSeconds);
    }

    public static long now() {
        return Instant.now().getEpochSecond();
    }

    /** Base64 so a value can never introduce a separator into the frame. */
    @NotNull
    public static String encodeField(@Nullable String value) {
        return value == null || value.isEmpty()
                ? "-"
                : Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    @Nullable
    public static String decodeField(@NotNull String encoded) {
        if ("-".equals(encoded) || encoded.isEmpty()) return null;

        try {
            String value = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            return value.isEmpty() ? null : value;
        } catch (Exception ignored) {
            return null;
        }
    }
}
