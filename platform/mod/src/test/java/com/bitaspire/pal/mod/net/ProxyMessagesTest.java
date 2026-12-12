package com.bitaspire.pal.mod.net;

import com.bitaspire.pal.Platform;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.Realm;
import com.bitaspire.pal.wire.RealmMessage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Loader-free, which is the point: Forge, NeoForge, Fabric and Sponge all run this code. */
class ProxyMessagesTest {

    private static final String SECRET = "a-real-secret";

    private static final class RecordingTransport implements MessageTransport {

        private final List<String> sent = new ArrayList<>();
        private boolean registered = false;

        @Override public void register(MessageTransport.@NotNull Sink sink) { registered = true; }
        @Override public void unregister() { registered = false; }

        @Override
        public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
            sent.add(channel + ":" + payload.length);
        }
    }

    private static ProxyMessages messages(String secret) {
        return new ProxyMessages(Platform.FABRIC, () -> "0.2.0", () -> secret, () -> 30);
    }

    @Test
    void announcesOverTheBoundTransport() {
        RecordingTransport transport = new RecordingTransport();
        ProxyMessages messages = messages(SECRET);
        messages.bind(transport);

        messages.announce(UUID.randomUUID());

        assertTrue(transport.registered);
        assertEquals(1, transport.sent.size());
        assertTrue(transport.sent.get(0).startsWith(HelloMessage.CHANNEL + ":"));
    }

    /** An unset secret has to stay silent rather than send something the proxy will reject. */
    @Test
    void sendsNothingWithoutAConfiguredSecret() {
        RecordingTransport transport = new RecordingTransport();
        ProxyMessages messages = messages("change-me");
        messages.bind(transport);

        messages.announce(UUID.randomUUID());
        assertTrue(transport.sent.isEmpty());
    }

    /**
     * The reason this exists: behind a proxy every player's socket address is the proxy's,
     * so without the forwarded one they all bind sessions to a single address.
     */
    @Test
    void keepsTheForwardedAddress() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        assertNull(messages.addressOf(player));

        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET);
        assertTrue(messages.accept(player, RealmMessage.CHANNEL, payload));

        assertNotNull(messages.addressOf(player));
        assertEquals("203.0.113.7", messages.addressOf(player).getHostAddress());
        assertEquals(Realm.AUTH, messages.realmOf(player));
    }

    @Test
    void tracksWhetherTheProxyForcedRealVerification() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        assertFalse(messages.wasVerified(player));

        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", null, true, SECRET);
        assertTrue(messages.accept(player, RealmMessage.CHANNEL, payload));

        assertTrue(messages.wasVerified(player));

        messages.forget(player);
        assertFalse(messages.wasVerified(player));
    }

    @Test
    void ignoresAMessageMeantForAnotherPlayer() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();
        byte[] payload = RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET);

        UUID other = UUID.randomUUID();
        assertFalse(messages.accept(other, RealmMessage.CHANNEL, payload));
        assertNull(messages.addressOf(other));
    }

    @Test
    void ignoresAnUnsignedOrForeignMessage() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        assertFalse(messages.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, "another-secret")));
        assertFalse(messages.accept(player, RealmMessage.CHANNEL, "garbage".getBytes()));
        assertNull(messages.addressOf(player));
    }

    @Test
    void ignoresChannelsItDoesNotOwn() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        assertFalse(messages.accept(player, "other:channel",
                RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET)));
    }

    @Test
    void autoDoesNotOverwriteARealmAlreadyGranted() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        messages.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.LOBBY, "lobby", null, false, SECRET));
        assertEquals(Realm.LOBBY, messages.realmOf(player));

        messages.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.AUTO, "lobby", null, false, SECRET));
        assertEquals(Realm.LOBBY, messages.realmOf(player));
    }

    @Test
    void forgetsAPlayerOnQuit() {
        ProxyMessages messages = messages(SECRET);
        UUID player = UUID.randomUUID();

        messages.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET));
        messages.forget(player);

        assertNull(messages.addressOf(player));
        assertEquals(Realm.AUTO, messages.realmOf(player));
    }

    @Test
    void unbindingDropsEverything() {
        RecordingTransport transport = new RecordingTransport();
        ProxyMessages messages = messages(SECRET);
        messages.bind(transport);

        UUID player = UUID.randomUUID();
        messages.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.AUTH, "auth-1", "203.0.113.7", false, SECRET));

        messages.unbind();
        assertFalse(transport.registered);
        assertNull(messages.addressOf(player));

        // Sending after unbind must not blow up on a loader that is already gone.
        messages.announce(player);
    }
}
