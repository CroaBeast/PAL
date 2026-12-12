package com.bitaspire.pal.mod.forwarding;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.UUID;

/**
 * Velocity's "modern" player-info forwarding: a login plugin message the backend has to
 * request on channel {@link #CHANNEL}, which Velocity answers with an HMAC-SHA256-signed
 * payload keyed with the same secret from its {@code forwarding-secret-file}.
 *
 * <p>The wire format belongs to Velocity, not PAL: a 32-byte signature, then a VarInt
 * version, a VarInt-prefixed UTF-8 address, a 16-byte UUID, and a VarInt-prefixed UTF-8
 * username. Later fields (skin properties, a signed chat key on newer versions) exist for
 * forwarding versions this class does not need, so it stops reading once it has enough to
 * trust the identity.
 */
@UtilityClass
public class VelocityForwarding {

    public final String CHANNEL = "velocity:player_info";

    private final int SIGNATURE_LENGTH = 32;

    /** Empty when the signature does not match: either the wrong secret, or a forged payload. */
    @NotNull
    public Optional<ForwardedIdentity> verify(byte @NotNull [] payload, @NotNull String secret) {
        if (payload.length <= SIGNATURE_LENGTH || !signatureMatches(payload, secret)) return Optional.empty();

        try {
            Reader reader = new Reader(payload, SIGNATURE_LENGTH);
            reader.readVarInt(); // Forwarding version. Every field read below is a fixed prefix of every version.
            InetAddress address = InetAddress.getByName(reader.readString());
            UUID uniqueId = reader.readUuid();
            String username = reader.readString();

            return Optional.of(ForwardedIdentity.trusted(address, uniqueId, username));
        } catch (Exception malformed) {
            // Signed but unreadable can only mean Velocity sent a shape this class does not
            // know yet: a forged payload cannot produce a matching HMAC in the first place.
            return Optional.empty();
        }
    }

    private boolean signatureMatches(byte @NotNull [] payload, @NotNull String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(payload, SIGNATURE_LENGTH, payload.length - SIGNATURE_LENGTH);
            byte[] expected = mac.doFinal();

            return MessageDigest.isEqual(expected, java.util.Arrays.copyOf(payload, SIGNATURE_LENGTH));
        } catch (Exception exception) {
            return false;
        }
    }

    /** Reads Velocity's wire primitives out of the plugin message payload. */
    private static final class Reader {

        private final byte[] data;
        private int position;

        private Reader(byte[] data, int start) {
            this.data = data;
            this.position = start;
        }

        int readVarInt() {
            int value = 0;
            int shift = 0;
            byte current;
            do {
                current = data[position++];
                value |= (current & 0x7F) << shift;
                shift += 7;
            } while ((current & 0x80) != 0);
            return value;
        }

        @NotNull
        String readString() {
            int length = readVarInt();
            String value = new String(data, position, length, StandardCharsets.UTF_8);
            position += length;
            return value;
        }

        @NotNull
        UUID readUuid() {
            return new UUID(readLong(), readLong());
        }

        private long readLong() {
            long value = 0;
            for (int i = 0; i < 8; i++) value = (value << 8) | (data[position++] & 0xFFL);
            return value;
        }
    }
}
