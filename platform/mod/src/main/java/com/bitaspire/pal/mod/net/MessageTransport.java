package com.bitaspire.pal.mod.net;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * How a loader moves raw plugin-message bytes to and from the proxy.
 *
 * <p>One implementation per loader, and nothing above it: everything that decides what
 * the bytes mean lives in {@link ProxyMessages}, which is built without Minecraft and is
 * shared by Forge, NeoForge, Fabric and Sponge alike.
 *
 * <p>Raw is the operative word. Forge's SimpleChannel and its equivalents wrap payloads in
 * their own framing to negotiate between mods, which a proxy does not speak: an
 * implementation has to reach for the loader's raw channel.
 */
public interface MessageTransport {

    /**
     * Registers the channels and starts routing incoming proxy messages. Called once,
     * before any player can join.
     */
    void register(@NotNull Sink sink);

    /** Stops routing. Called on shutdown. */
    void unregister();

    /**
     * Sends bytes to the proxy over that player's connection. A plugin message has no
     * other way to travel, which is why nothing can be announced before someone joins.
     *
     * <p>Does nothing when the player is gone: they may have disconnected between the
     * database callback and this call.
     */
    void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload);

    /** Where a transport hands whatever arrived, without having to know what it means. */
    interface Sink {

        /** @return true when the payload was understood, for a transport that wants to log */
        boolean accept(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload);
    }

    /** A loader that cannot talk to a proxy yet. Everything else still works. */
    MessageTransport NONE = new MessageTransport() {

        @Override
        public void register(@NotNull Sink sink) {}

        @Override
        public void unregister() {}

        @Override
        public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {}
    };
}
