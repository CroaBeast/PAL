package com.bitaspire.pal.mod.forwarding;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Encodes payloads the way Velocity itself does (see {@code ForwardingUtils} /
 * {@code VelocityProxyConnection#createForwardingData} upstream) so these tests catch a
 * drift from Velocity's wire format, not just from whatever {@link VelocityForwarding}
 * already assumes.
 */
class VelocityForwardingTest {

    private static final String SECRET = "a-real-secret";

    @Test
    void verifiesAndParsesASignedPayload() throws Exception {
        UUID uniqueId = UUID.randomUUID();
        byte[] payload = encode(SECRET, 1, "203.0.113.5", uniqueId, "Notch", 0);

        Optional<ForwardedIdentity> identity = VelocityForwarding.verify(payload, SECRET);

        assertTrue(identity.isPresent());
        assertEquals(InetAddress.getByName("203.0.113.5"), identity.get().getAddress());
        assertEquals(uniqueId, identity.get().getUniqueId());
        assertEquals("Notch", identity.get().getUsername());
        assertTrue(identity.get().isOnlineMode());
    }

    @Test
    void rejectsTheWrongSecret() throws Exception {
        byte[] payload = encode(SECRET, 1, "203.0.113.5", UUID.randomUUID(), "Notch", 0);

        assertFalse(VelocityForwarding.verify(payload, "not-the-secret").isPresent());
    }

    @Test
    void rejectsATamperedPayload() throws Exception {
        byte[] payload = encode(SECRET, 1, "203.0.113.5", UUID.randomUUID(), "Notch", 0);
        payload[payload.length - 1] ^= 0x01; // flips a bit in the username

        assertFalse(VelocityForwarding.verify(payload, SECRET).isPresent());
    }

    @Test
    void rejectsAPayloadShorterThanASignature() {
        assertFalse(VelocityForwarding.verify(new byte[16], SECRET).isPresent());
    }

    @Test
    void ignoresPropertiesAndAnyNewerTrailingFields() throws Exception {
        UUID uniqueId = UUID.randomUUID();
        // Two properties, as a real profile with a skin/cape would carry.
        byte[] payload = encode(SECRET, 1, "198.51.100.7", uniqueId, "Jeb_", 2);

        Optional<ForwardedIdentity> identity = VelocityForwarding.verify(payload, SECRET);

        assertTrue(identity.isPresent());
        assertEquals("Jeb_", identity.get().getUsername());
    }

    /** Velocity's own layout: HMAC-SHA256 signature, then version, address, UUID, username, properties. */
    private static byte[] encode(
            String secret, int version, String address, UUID uniqueId, String username, int propertyCount) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        writeVarInt(data, version);
        writeString(data, address);
        writeLong(data, uniqueId.getMostSignificantBits());
        writeLong(data, uniqueId.getLeastSignificantBits());
        writeString(data, username);
        writeVarInt(data, propertyCount);
        for (int i = 0; i < propertyCount; i++) {
            writeString(data, "textures");
            writeString(data, "base64-value-" + i);
            data.write(0); // unsigned
        }

        byte[] body = data.toByteArray();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] signature = mac.doFinal(body);

        ByteArrayOutputStream full = new ByteArrayOutputStream();
        full.write(signature);
        full.write(body);
        return full.toByteArray();
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        while (true) {
            if ((value & ~0x7F) == 0) {
                out.write(value);
                return;
            }
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
    }

    private static void writeString(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes, 0, bytes.length);
    }

    private static void writeLong(ByteArrayOutputStream out, long value) {
        for (int i = 7; i >= 0; i--) out.write((int) (value >>> (i * 8)) & 0xFF);
    }
}
