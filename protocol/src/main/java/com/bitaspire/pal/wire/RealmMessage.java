package com.bitaspire.pal.wire;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Proxy to backend: which realm a player is being sent to, the address they really came
 * from, and whether the proxy forced real Mojang verification for this connection.
 *
 * <pre>3|playerId|REALM|server|address|verified|issuedAt|signature</pre>
 *
 * <p>Versions 1 and 2 are still accepted on decode: 1 is the same frame without the address
 * or verified fields, 2 is without verified. Older backends are still out there sending
 * both.
 *
 * <p>{@code verified} is never something a backend can trust from a bare BungeeCord/Velocity
 * legacy handshake &mdash; that format is unsigned and forgeable by anyone who reaches the
 * backend directly. This field carries it instead: the proxy already knows, from forcing
 * (or not forcing) real online-mode on the client during login, whether Mojang actually
 * vouched for this player, and this is that fact, signed the same way as everything else on
 * this channel.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class RealmMessage {

    public static final String CHANNEL = "pal:realm";

    private static final String VERSION = "3";
    private static final String V2_VERSION = "2";
    private static final String LEGACY_VERSION = "1";

    // Only IP literals: resolving a hostname here would run a DNS lookup on the server thread.
    private static final Pattern LITERAL = Pattern.compile("[0-9a-fA-F.:%]+");

    @NotNull
    private final Realm realm;

    @Nullable
    private final InetAddress address;

    private final boolean verified;

    private final long issuedAt;

    public static byte[] encode(
            @NotNull UUID playerId,
            @NotNull Realm realm,
            @NotNull String server,
            @Nullable String hostAddress,
            boolean verified,
            @NotNull String secret
    ) {
        if (!MessageSigner.hasUsableSecret(secret)) return new byte[0];

        String signed = VERSION + "|" + playerId + "|" + realm.name()
                + "|" + MessageSigner.encodeField(server)
                + "|" + MessageSigner.encodeField(hostAddress)
                + "|" + (verified ? "1" : "0")
                + "|" + MessageSigner.now();

        String signature = MessageSigner.sign(signed, secret);
        if (signature.isEmpty()) return new byte[0];

        return (signed + "|" + signature).getBytes(StandardCharsets.UTF_8);
    }

    @NotNull
    public static Optional<RealmMessage> decode(
            @NotNull UUID expectedPlayer,
            byte[] payload,
            @NotNull String secret,
            int skewSeconds
    ) {
        if (!MessageSigner.hasUsableSecret(secret)) return Optional.empty();

        String[] parts = new String(payload, StandardCharsets.UTF_8).split("\\|", -1);

        boolean legacy = parts.length == 6 && LEGACY_VERSION.equals(parts[0]);
        boolean v2 = parts.length == 7 && V2_VERSION.equals(parts[0]);
        boolean current = parts.length == 8 && VERSION.equals(parts[0]);
        if (!legacy && !v2 && !current) return Optional.empty();

        int issuedIndex = legacy ? 4 : current ? 6 : 5;
        int signatureIndex = issuedIndex + 1;

        try {
            if (!expectedPlayer.equals(UUID.fromString(parts[1]))) return Optional.empty();

            long issuedAt = Long.parseLong(parts[issuedIndex]);
            if (!MessageSigner.withinSkew(issuedAt, skewSeconds)) return Optional.empty();

            StringBuilder signed = new StringBuilder(parts[0]);
            for (int index = 1; index <= issuedIndex; index++) signed.append('|').append(parts[index]);

            if (!MessageSigner.matches(signed.toString(), parts[signatureIndex], secret))
                return Optional.empty();

            return Optional.of(new RealmMessage(
                    Realm.from(parts[2], Realm.AUTO),
                    legacy ? null : address(parts[4]),
                    current && "1".equals(parts[5]),
                    issuedAt));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    @Nullable
    private static InetAddress address(@NotNull String encoded) {
        String value = MessageSigner.decodeField(encoded);
        if (value == null || !LITERAL.matcher(value).matches()) return null;

        try {
            return InetAddress.getByName(value);
        } catch (Exception ignored) {
            return null;
        }
    }
}
