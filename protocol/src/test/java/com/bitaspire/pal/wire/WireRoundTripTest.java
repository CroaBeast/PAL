package com.bitaspire.pal.wire;

import com.bitaspire.pal.Platform;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The encoder and the decoder used to live in different modules that could not see each
 * other, so every test had to re-implement the other half and no test could catch the two
 * drifting apart. These run both halves against each other.
 */
class WireRoundTripTest {

    private static final String SECRET = "a-real-secret";

    @Test
    void helloSurvivesTheRoundTrip() {
        byte[] payload = HelloMessage.encode(Platform.FABRIC, "0.2.0", SECRET);
        Optional<HelloMessage> decoded = HelloMessage.decode(payload, SECRET, 30);

        assertTrue(decoded.isPresent());
        assertEquals(Platform.FABRIC, decoded.get().getPlatform());
        assertEquals("0.2.0", decoded.get().getPalVersion());
        assertTrue(decoded.get().getPlatform().isModded());
    }

    @Test
    void helloKeepsEveryPlatformDistinct() {
        for (Platform platform : Platform.values()) {
            Optional<HelloMessage> decoded =
                    HelloMessage.decode(HelloMessage.encode(platform, "0.2.0", SECRET), SECRET, 30);

            assertTrue(decoded.isPresent(), platform.name());
            assertEquals(platform, decoded.get().getPlatform(), platform.name());
        }
    }

    @Test
    void helloRejectsAForeignSignature() {
        byte[] payload = HelloMessage.encode(Platform.FABRIC, "0.2.0", "another-secret");
        assertFalse(HelloMessage.decode(payload, SECRET, 30).isPresent());
    }

    @Test
    void helloRejectsATamperedPlatform() {
        String signed = new String(HelloMessage.encode(Platform.FABRIC, "0.2.0", SECRET), StandardCharsets.UTF_8);
        byte[] tampered = signed.replace("|FABRIC|", "|PAPER|").getBytes(StandardCharsets.UTF_8);

        assertFalse(HelloMessage.decode(tampered, SECRET, 30).isPresent());
    }

    @Test
    void realmSurvivesTheRoundTripWithAnAddress() {
        UUID player = UUID.randomUUID();
        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET);

        Optional<RealmMessage> decoded = RealmMessage.decode(player, payload, SECRET, 30);
        assertTrue(decoded.isPresent());
        assertEquals(Realm.AUTH, decoded.get().getRealm());
        assertNotNull(decoded.get().getAddress());
        assertEquals("203.0.113.7", decoded.get().getAddress().getHostAddress());
    }

    @Test
    void realmSurvivesWithoutAnAddress() {
        UUID player = UUID.randomUUID();
        Optional<RealmMessage> decoded = RealmMessage.decode(
                player, RealmMessage.encode(player, Realm.LOBBY, "lobby", null, false, SECRET), SECRET, 30);

        assertTrue(decoded.isPresent());
        assertEquals(Realm.LOBBY, decoded.get().getRealm());
        assertNull(decoded.get().getAddress());
    }

    @Test
    void realmCarriesWhetherTheProxyForcedRealVerification() {
        UUID player = UUID.randomUUID();
        byte[] verified = RealmMessage.encode(player, Realm.LOBBY, "lobby", null, true, SECRET);
        byte[] unverified = RealmMessage.encode(player, Realm.LOBBY, "lobby", null, false, SECRET);

        assertTrue(RealmMessage.decode(player, verified, SECRET, 30).get().isVerified());
        assertFalse(RealmMessage.decode(player, unverified, SECRET, 30).get().isVerified());
    }

    @Test
    void realmIsBoundToOnePlayer() {
        UUID player = UUID.randomUUID();
        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", null, false, SECRET);

        assertFalse(RealmMessage.decode(UUID.randomUUID(), payload, SECRET, 30).isPresent());
    }

    @Test
    void realmRefusesAHostnameInTheAddressField() {
        UUID player = UUID.randomUUID();
        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", "evil.example.com", false, SECRET);

        // Signature still valid; the field is dropped so no DNS lookup can be provoked.
        Optional<RealmMessage> decoded = RealmMessage.decode(player, payload, SECRET, 30);
        assertTrue(decoded.isPresent());
        assertNull(decoded.get().getAddress());
    }

    @Test
    void realmStillAcceptsTheOlderFrames() {
        UUID player = UUID.randomUUID();
        String v1Signed = "1|" + player + "|LOBBY|" + MessageSigner.encodeField("lobby") + "|" + MessageSigner.now();
        byte[] v1 = (v1Signed + "|" + MessageSigner.sign(v1Signed, SECRET)).getBytes(StandardCharsets.UTF_8);

        Optional<RealmMessage> decodedV1 = RealmMessage.decode(player, v1, SECRET, 30);
        assertTrue(decodedV1.isPresent());
        assertEquals(Realm.LOBBY, decodedV1.get().getRealm());
        assertNull(decodedV1.get().getAddress());
        assertFalse(decodedV1.get().isVerified());

        String v2Signed = "2|" + player + "|AUTH|" + MessageSigner.encodeField("auth-1") + "|-|" + MessageSigner.now();
        byte[] v2 = (v2Signed + "|" + MessageSigner.sign(v2Signed, SECRET)).getBytes(StandardCharsets.UTF_8);

        Optional<RealmMessage> decodedV2 = RealmMessage.decode(player, v2, SECRET, 30);
        assertTrue(decodedV2.isPresent());
        assertEquals(Realm.AUTH, decodedV2.get().getRealm());
        assertFalse(decodedV2.get().isVerified());
    }

    @Test
    void anUnsetSecretNeitherSendsNorAccepts() {
        UUID player = UUID.randomUUID();

        assertEquals(0, HelloMessage.encode(Platform.PAPER, "0.2.0", "change-me").length);
        assertEquals(0, HelloMessage.encode(Platform.PAPER, "0.2.0", "").length);
        assertEquals(0, RealmMessage.encode(player, Realm.AUTH, "auth-1", null, false, "  ").length);

        byte[] valid = HelloMessage.encode(Platform.PAPER, "0.2.0", SECRET);
        assertFalse(HelloMessage.decode(valid, "change-me", 30).isPresent());
        assertFalse(HelloMessage.decode(valid, "", 30).isPresent());
    }

    @Test
    void bothMessagesRejectAReplay() {
        UUID player = UUID.randomUUID();
        String helloSigned = "1|PAPER|" + MessageSigner.encodeField("0.2.0") + "|" + (MessageSigner.now() - 600);
        byte[] hello = (helloSigned + "|" + MessageSigner.sign(helloSigned, SECRET)).getBytes(StandardCharsets.UTF_8);
        assertFalse(HelloMessage.decode(hello, SECRET, 30).isPresent());

        String realmSigned = "3|" + player + "|AUTH|" + MessageSigner.encodeField("auth-1") + "|-|0|"
                + (MessageSigner.now() - 600);
        byte[] realm = (realmSigned + "|" + MessageSigner.sign(realmSigned, SECRET)).getBytes(StandardCharsets.UTF_8);
        assertFalse(RealmMessage.decode(player, realm, SECRET, 30).isPresent());
    }

    @Test
    void bothMessagesRejectGarbage() {
        UUID player = UUID.randomUUID();

        assertFalse(HelloMessage.decode(new byte[0], SECRET, 30).isPresent());
        assertFalse(HelloMessage.decode("nonsense".getBytes(StandardCharsets.UTF_8), SECRET, 30).isPresent());
        assertFalse(RealmMessage.decode(player, new byte[0], SECRET, 30).isPresent());
        assertFalse(RealmMessage.decode(player, "4|a|b|c|d|e|f|g".getBytes(StandardCharsets.UTF_8), SECRET, 30).isPresent());
    }

    @Test
    void unknownPlatformNamesDoNotBecomeAnotherPlatform() {
        assertEquals(Platform.UNKNOWN, Platform.from("SOMETHING_NEW"));
        assertEquals(Platform.UNKNOWN, Platform.from(null));
        assertEquals(Platform.FABRIC, Platform.from("FABRIC"));
    }
}
