package com.bitaspire.pal.mod.forwarding;

import com.bitaspire.pal.protocol.mojang.MojangProfileClient;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import java.util.UUID;

/**
 * BungeeCord IP forwarding, which Velocity's {@code legacy} mode also speaks: the proxy
 * appends its data to the handshake's host field, separated by NUL, instead of the
 * hostname a direct connection would send there.
 *
 * <pre>originalHost\0realIp\0uuid\0propertiesJson</pre>
 *
 * <p>Nothing here is signed. A client that connects directly, bypassing the proxy, can put
 * anything it wants in the host field, so this is never treated as proof of who a player
 * is &mdash; only as the address/UUID to prefer over the raw socket once something else
 * (a password, a session) has actually authenticated them.
 */
@UtilityClass
public class LegacyForwarding {

    private final int MIN_PARTS = 3;

    /** Empty when {@code host} does not look like a forwarded handshake at all. */
    @NotNull
    public Optional<ForwardedIdentity> parse(@Nullable String host) {
        if (host == null || host.indexOf('\0') < 0) return Optional.empty();

        String[] parts = host.split("\0", -1);
        if (parts.length < MIN_PARTS) return Optional.empty();

        try {
            InetAddress address = InetAddress.getByName(parts[1].trim());
            UUID uniqueId = MojangProfileClient.toUuid(parts[2].trim());

            // The username is not part of this format; the login packet the client already
            // sent right after the handshake carries it, and the caller supplies that.
            return Optional.of(ForwardedIdentity.unverified(address, uniqueId, uniqueId.toString()));
        } catch (UnknownHostException | IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }
}
