package com.bitaspire.pal.wire;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Backend to proxy: a player just authenticated, or just stopped being authenticated.
 *
 * <p>The session bridge already carries this, but a proxy on {@code DATABASE} mode only
 * sees it when its next poll comes around. This says it immediately over the connection
 * the player is already on, so the proxy can move them the moment {@code /login} returns.
 * It is a hint, never a grant: the proxy still validates the session through the bridge
 * before letting anyone past the auth server.
 *
 * <pre>1|playerId|STATE|issuedAt|signature</pre>
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class StateMessage {

    public static final String CHANNEL = "pal:state";

    private static final String VERSION = "1";

    @NotNull
    private final State state;

    private final long issuedAt;

    /** Empty when the secret is unusable, which the caller treats as "do not send". */
    public static byte[] encode(@NotNull UUID playerId, @NotNull State state, @NotNull String secret) {
        if (!MessageSigner.hasUsableSecret(secret)) return new byte[0];

        String signed = VERSION + "|" + playerId + "|" + state.name() + "|" + MessageSigner.now();

        String signature = MessageSigner.sign(signed, secret);
        if (signature.isEmpty()) return new byte[0];

        return (signed + "|" + signature).getBytes(StandardCharsets.UTF_8);
    }

    @NotNull
    public static Optional<StateMessage> decode(
            @NotNull UUID expectedPlayer,
            byte[] payload,
            @NotNull String secret,
            int skewSeconds
    ) {
        if (!MessageSigner.hasUsableSecret(secret)) return Optional.empty();

        String[] parts = new String(payload, StandardCharsets.UTF_8).split("\\|", -1);
        if (parts.length != 5 || !VERSION.equals(parts[0])) return Optional.empty();

        try {
            if (!expectedPlayer.equals(UUID.fromString(parts[1]))) return Optional.empty();

            long issuedAt = Long.parseLong(parts[3]);
            if (!MessageSigner.withinSkew(issuedAt, skewSeconds)) return Optional.empty();

            String signed = parts[0] + "|" + parts[1] + "|" + parts[2] + "|" + parts[3];
            if (!MessageSigner.matches(signed, parts[4], secret)) return Optional.empty();

            State state = State.from(parts[2]);
            return state == null ? Optional.empty() : Optional.of(new StateMessage(state, issuedAt));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    public enum State {
        AUTHENTICATED,
        UNAUTHENTICATED;

        static State from(@NotNull String value) {
            for (State state : values())
                if (state.name().equals(value)) return state;
            return null;
        }
    }
}
