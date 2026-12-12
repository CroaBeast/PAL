package com.bitaspire.pal.wire;

import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.identity.IdentityType;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The backend and the proxy each carried their own copy of this frame and no test could
 * see both. These are the ones that copy pair could never have.
 */
class BridgeCodecTest {

    private static final String SECRET = "a-real-secret";
    private static final long NO_SKEW = 0L;
    private static final long SKEW = 15_000L;

    private static BridgeCodec codec(long skewMillis) {
        return new BridgeCodec(SECRET, true, skewMillis);
    }

    private static BridgePayload.BridgePayloadBuilder payload() {
        return BridgePayload.builder()
                .uniqueId(UUID.randomUUID())
                .name("Notch")
                .sessionId("session-1")
                .source("PREMIUM")
                .identityType(IdentityType.JAVA_PREMIUM)
                .identityTrust(IdentityTrust.VERIFIED_SESSION)
                .authenticatedAtMillis(1_700_000_000_000L)
                .expiresAtMillis(0L)
                .addressHash("hash")
                .sourceServer("lobby-1");
    }

    @Test
    void roundTripsEveryField() {
        BridgePayload original = payload().build();

        Optional<BridgePayload> decoded = codec(NO_SKEW).decodeSession(codec(NO_SKEW).encodeSession(original));

        assertTrue(decoded.isPresent());
        BridgePayload result = decoded.get();
        assertEquals(original.getUniqueId(), result.getUniqueId());
        assertEquals("Notch", result.getName());
        assertEquals("session-1", result.getSessionId());
        assertEquals("PREMIUM", result.getSource());
        assertEquals(IdentityType.JAVA_PREMIUM, result.getIdentityType());
        assertEquals(IdentityTrust.VERIFIED_SESSION, result.getIdentityTrust());
        assertEquals(1_700_000_000_000L, result.getAuthenticatedAtMillis());
        assertEquals("hash", result.getAddressHash());
    }

    /** The backend used to write this field and drop it when reading its own frame back. */
    @Test
    void keepsTheSourceServer() {
        BridgeCodec codec = codec(NO_SKEW);

        Optional<BridgePayload> decoded = codec.decodeSession(codec.encodeSession(payload().build()));

        assertTrue(decoded.isPresent());
        assertEquals("lobby-1", decoded.get().getSourceServer());
    }

    /** The backend's decoder used to refuse anything that was not a session. */
    @Test
    void decodesADelete() {
        BridgeCodec codec = codec(NO_SKEW);
        UUID revoked = UUID.randomUUID();

        Optional<BridgeCodec.Message> decoded = codec.decode(codec.encodeDelete(revoked));

        assertTrue(decoded.isPresent());
        assertEquals(BridgeCodec.Message.Type.DELETE, decoded.get().getType());
        assertEquals(revoked, decoded.get().getUniqueId());
        assertNull(decoded.get().getPayload());
    }

    @Test
    void refusesADeleteWhenAskedForASession() {
        BridgeCodec codec = codec(NO_SKEW);
        assertFalse(codec.decodeSession(codec.encodeDelete(UUID.randomUUID())).isPresent());
    }

    @Test
    void refusesAnotherSecret() {
        String wire = codec(NO_SKEW).encodeSession(payload().build());
        assertFalse(new BridgeCodec("a-different-secret", true, NO_SKEW).decodeSession(wire).isPresent());
    }

    @Test
    void refusesATamperedName() {
        BridgeCodec codec = codec(NO_SKEW);
        String wire = codec.encodeSession(payload().build());

        String[] parts = wire.split("\\|", -1);
        parts[3] = Base64.getUrlEncoder().withoutPadding().encodeToString("Herobrine".getBytes(StandardCharsets.UTF_8));

        assertFalse(codec.decodeSession(String.join("|", parts)).isPresent());
    }

    @Test
    void refusesTheDefaultSecretWhenRequired() {
        BridgeCodec strict = new BridgeCodec("change-me", true, NO_SKEW);
        assertFalse(strict.decodeSession(codec(NO_SKEW).encodeSession(payload().build())).isPresent());
    }

    /** A separator inside a value must not be able to shift the frame. */
    @Test
    void survivesASeparatorInAValue() {
        BridgeCodec codec = codec(NO_SKEW);
        BridgePayload original = payload().name("we|ird").sessionId("a|b|c").build();

        Optional<BridgePayload> decoded = codec.decodeSession(codec.encodeSession(original));

        assertTrue(decoded.isPresent());
        assertEquals("we|ird", decoded.get().getName());
        assertEquals("a|b|c", decoded.get().getSessionId());
    }

    @Test
    void dropsAnExpiredSession() {
        BridgeCodec codec = codec(NO_SKEW);
        String wire = codec.encodeSession(payload().expiresAtMillis(System.currentTimeMillis() - 1_000L).build());

        assertFalse(codec.decodeSession(wire).isPresent());
        // Still a well formed frame: only the expiry took it out.
        assertTrue(codec.decode(wire).isPresent());
    }

    @Test
    void keepsASessionThatHasNotExpired() {
        BridgeCodec codec = codec(NO_SKEW);
        String wire = codec.encodeSession(payload().expiresAtMillis(System.currentTimeMillis() + 60_000L).build());

        assertTrue(codec.decodeSession(wire).isPresent());
    }

    /**
     * The two sides disagree here on purpose: the proxy validates skew and the backend
     * passes zero to keep the behaviour it always had.
     */
    @Test
    void skewOnlyBitesWhenItIsEnabled() {
        String fromTheFuture = frameIssuedAt(System.currentTimeMillis() + 10 * 60_000L);

        assertFalse(codec(SKEW).decodeSession(fromTheFuture).isPresent());
        assertTrue(codec(NO_SKEW).decodeSession(fromTheFuture).isPresent());
    }

    @Test
    void refusesGarbage() {
        BridgeCodec codec = codec(NO_SKEW);

        assertFalse(codec.decode(null).isPresent());
        assertFalse(codec.decode("").isPresent());
        assertFalse(codec.decode("not-a-frame").isPresent());
        assertFalse(codec.decode("1|session|nonsense|x").isPresent());
    }

    /**
     * Pins the frame itself. Signing is recomputed here rather than through the codec, so
     * a change to the layout or the base64 alphabet fails instead of silently shipping a
     * format no deployed proxy can read.
     */
    @Test
    void writesTheAgreedFrame() {
        UUID uniqueId = UUID.randomUUID();
        String wire = codec(NO_SKEW).encodeSession(payload().uniqueId(uniqueId).build());

        int separator = wire.lastIndexOf('|');
        String frame = wire.substring(0, separator);
        String[] parts = frame.split("\\|", -1);

        assertEquals(13, parts.length);
        assertEquals("1", parts[0]);
        assertEquals("session", parts[1]);
        assertEquals(uniqueId.toString(), parts[2]);
        assertEquals(base64("Notch"), parts[3]);
        assertEquals("JAVA_PREMIUM", parts[6]);
        assertEquals("VERIFIED_SESSION", parts[7]);
        assertEquals("1700000000000", parts[8]);
        assertEquals("0", parts[9]);
        assertEquals(base64("lobby-1"), parts[11]);
        assertEquals(hmac(frame), wire.substring(separator + 1));
    }

    @Test
    void writesAbsentFieldsAsADash() {
        String wire = codec(NO_SKEW).encodeSession(payload().addressHash(null).sourceServer(null).build());
        String[] parts = wire.split("\\|", -1);

        assertEquals("-", parts[10]);
        assertEquals("-", parts[11]);

        Optional<BridgePayload> decoded = codec(NO_SKEW).decodeSession(wire);
        assertTrue(decoded.isPresent());
        assertNull(decoded.get().getAddressHash());
        assertNull(decoded.get().getSourceServer());
    }

    @Test
    void fallsBackOnAnUnknownEnumName() {
        BridgeCodec codec = codec(NO_SKEW);
        String[] parts = codec.encodeSession(payload().build()).split("\\|", -1);
        parts[6] = "SOMETHING_ELSE";
        parts[7] = "SOMETHING_ELSE";

        String frame = String.join("|", java.util.Arrays.copyOfRange(parts, 0, parts.length - 1));
        Optional<BridgePayload> decoded = codec.decodeSession(frame + "|" + hmac(frame));

        assertTrue(decoded.isPresent());
        assertEquals(IdentityType.UNKNOWN, decoded.get().getIdentityType());
        assertEquals(IdentityTrust.UNVERIFIED, decoded.get().getIdentityTrust());
    }

    private static String base64(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmac(String frame) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(frame.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** A frame whose issuedAt is moved, re-signed so only the timestamp is under test. */
    private static String frameIssuedAt(long issuedAtMillis) {
        String[] parts = codec(NO_SKEW).encodeSession(payload().build()).split("\\|", -1);
        parts[12] = String.valueOf(issuedAtMillis);

        String frame = String.join("|", java.util.Arrays.copyOfRange(parts, 0, parts.length - 1));
        assertNotNull(frame);
        return frame + "|" + hmac(frame);
    }
}
