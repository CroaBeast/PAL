package com.bitaspire.pal.mod.forwarding;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.net.InetAddress;
import java.util.UUID;

/**
 * What a proxy said about a connecting player, once its forwarding has been read (and, for
 * {@link ForwardingMode#VELOCITY_MODERN}, verified against the shared secret).
 *
 * <p>{@code onlineMode} is true only for modern forwarding: Velocity does not hand a backend
 * a signed payload unless it already proved the player owns that Mojang account. Legacy
 * forwarding carries the same fields but nothing stops a rogue client from forging them, so
 * it is never treated as proof of ownership on its own.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ForwardedIdentity {

    @NotNull
    private final InetAddress address;

    @NotNull
    private final UUID uniqueId;

    @NotNull
    private final String username;

    private final boolean onlineMode;

    @NotNull
    public static ForwardedIdentity trusted(@NotNull InetAddress address, @NotNull UUID uniqueId, @NotNull String username) {
        return new ForwardedIdentity(address, uniqueId, username, true);
    }

    @NotNull
    public static ForwardedIdentity unverified(@NotNull InetAddress address, @NotNull UUID uniqueId, @NotNull String username) {
        return new ForwardedIdentity(address, uniqueId, username, false);
    }
}
