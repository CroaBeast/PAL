package com.bitaspire.pal.mod.forwarding;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * How a modded backend trusts a proxy's account of who a connecting player really is.
 *
 * <p>Vanilla loaders speak neither BungeeCord's nor Velocity's forwarding on their own;
 * without one of these a proxy in front of a modded server either rejects the connection
 * (Velocity {@code modern}, which kicks a backend that never answers its handshake) or lets
 * it through with the proxy's own address standing in for every player (BungeeCord/Velocity
 * {@code legacy}).
 */
public enum ForwardingMode {

    /** No proxy in front, or one whose forwarding this backend does not need to read. */
    NONE,

    /** BungeeCord IP forwarding, and Velocity's {@code legacy} mode: unsigned, in the handshake host string. */
    LEGACY,

    /** Velocity's {@code modern} mode: a signed login plugin message on {@code velocity:player_info}. */
    VELOCITY_MODERN;

    @NotNull
    public static ForwardingMode from(@Nullable String value) {
        if (value == null) return NONE;

        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException ignored) {
            return NONE;
        }
    }
}
