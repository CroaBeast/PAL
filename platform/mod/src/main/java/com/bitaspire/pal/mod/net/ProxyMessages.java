package com.bitaspire.pal.mod.net;

import com.bitaspire.pal.Platform;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.Realm;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * What proxy messages mean, for every modded loader at once.
 *
 * <p>Written against {@link MessageTransport} rather than any loader API, so Forge,
 * NeoForge, Fabric and Sponge share this and contribute only the plumbing.
 */
@RequiredArgsConstructor
public final class ProxyMessages {

    @NotNull private final Platform platform;
    @NotNull private final Supplier<String> modVersion;
    @NotNull private final Supplier<String> secret;
    @NotNull private final Supplier<Integer> skewSeconds;

    // The address the proxy says the player really came from. Their socket address is the
    // proxy's, so without this every player behind one shares a single address, and PAL
    // binds sessions to it.
    private final Map<UUID, InetAddress> forwarded = new ConcurrentHashMap<>();
    private final Map<UUID, Realm> realms = new ConcurrentHashMap<>();
    // Whether the proxy forced real Mojang verification for this connection. Only ever set
    // true: a player the proxy never vouched for simply has no entry here, same as one who
    // never connected through a proxy at all.
    private final Map<UUID, Boolean> verified = new ConcurrentHashMap<>();

    private MessageTransport transport = MessageTransport.NONE;

    // Told whenever a proxy grants a realm, so the pre-auth guard can apply it. Set once,
    // before any player can join.
    @Setter
    @NotNull
    private volatile BiConsumer<UUID, Realm> realmListener = (playerId, realm) -> {};

    public void bind(@NotNull MessageTransport transport) {
        this.transport = transport;
        transport.register(this::accept);
    }

    public void unbind() {
        transport.unregister();
        transport = MessageTransport.NONE;
        forwarded.clear();
        realms.clear();
        verified.clear();
    }

    /** Tells the proxy what this server runs. Silent when the secret is still unset. */
    public void announce(@NotNull UUID playerId) {
        byte[] payload = HelloMessage.encode(platform, modVersion.get(), secret.get());
        if (payload.length > 0) transport.send(playerId, HelloMessage.CHANNEL, payload);
    }

    /**
     * Tells the proxy this player just authenticated, or just stopped being authenticated,
     * without waiting for it to notice through the session bridge. Silent when the secret
     * is still unset, same as everything else PAL puts on the wire.
     */
    public void publish(@NotNull UUID playerId, @NotNull StateMessage.State state) {
        byte[] payload = StateMessage.encode(playerId, state, secret.get());
        if (payload.length > 0) transport.send(playerId, StateMessage.CHANNEL, payload);
    }

    /**
     * Handed every incoming proxy message by the transport.
     *
     * @return true when the payload was understood, for a transport that wants to log
     */
    public boolean accept(@NotNull UUID playerId, @NotNull String channel, byte[] payload) {
        if (!RealmMessage.CHANNEL.equals(channel)) return false;

        Optional<RealmMessage> message = RealmMessage.decode(playerId, payload, secret.get(), skewSeconds.get());
        if (!message.isPresent()) return false;

        if (message.get().getAddress() != null) forwarded.put(playerId, message.get().getAddress());
        if (message.get().isVerified()) verified.put(playerId, Boolean.TRUE);

        Realm realm = message.get().getRealm();
        if (realm != Realm.AUTO) {
            realms.put(playerId, realm);
            realmListener.accept(playerId, realm);
        }
        return true;
    }

    /**
     * The player's real address when a proxy vouched for it, otherwise null so the caller
     * falls back to the socket.
     */
    @Nullable
    public InetAddress addressOf(@NotNull UUID playerId) {
        return forwarded.get(playerId);
    }

    /**
     * Whether the proxy forced real Mojang verification for this player and said so over
     * {@code pal:realm}. Proof of ownership, the same as the vanilla encryption handshake
     * would give a backend running its own online-mode &mdash; unlike a bare BungeeCord or
     * Velocity-legacy handshake, which anyone reaching the backend directly can forge.
     */
    public boolean wasVerified(@NotNull UUID playerId) {
        return verified.getOrDefault(playerId, Boolean.FALSE);
    }

    @NotNull
    public Realm realmOf(@NotNull UUID playerId) {
        Realm realm = realms.get(playerId);
        return realm == null ? Realm.AUTO : realm;
    }

    public void forget(@NotNull UUID playerId) {
        forwarded.remove(playerId);
        realms.remove(playerId);
        verified.remove(playerId);
    }
}
