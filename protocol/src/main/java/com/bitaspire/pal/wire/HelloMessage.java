package com.bitaspire.pal.wire;

import com.bitaspire.pal.Platform;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Backend to proxy: what this server actually runs.
 *
 * <p>The proxy has no other way to know. It routes by the server names in its own config,
 * and the only thing it can ask a backend unprompted is a status ping, whose software
 * string is absent on Fabric and spoofable everywhere.
 *
 * <pre>1|PLATFORM|version|issuedAt|signature</pre>
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class HelloMessage {

    public static final String CHANNEL = "pal:hello";

    private static final String VERSION = "1";
    private static final Pattern NAME = Pattern.compile("[A-Z_]{1,32}");
    private static final int MAX_VERSION_LENGTH = 64;

    @NotNull
    private final Platform platform;

    @NotNull
    private final String palVersion;

    private final long issuedAt;

    /** Empty when the secret is unusable, which the caller treats as "do not send". */
    public static byte[] encode(@NotNull Platform platform, @NotNull String palVersion, @NotNull String secret) {
        if (!MessageSigner.hasUsableSecret(secret)) return new byte[0];

        String signed = VERSION + "|" + platform.name()
                + "|" + MessageSigner.encodeField(palVersion)
                + "|" + MessageSigner.now();

        String signature = MessageSigner.sign(signed, secret);
        if (signature.isEmpty()) return new byte[0];

        return (signed + "|" + signature).getBytes(StandardCharsets.UTF_8);
    }

    @NotNull
    public static Optional<HelloMessage> decode(byte[] payload, @NotNull String secret, int skewSeconds) {
        if (!MessageSigner.hasUsableSecret(secret)) return Optional.empty();

        String[] parts = new String(payload, StandardCharsets.UTF_8).split("\\|", -1);
        if (parts.length != 5 || !VERSION.equals(parts[0])) return Optional.empty();

        try {
            long issuedAt = Long.parseLong(parts[3]);
            if (!MessageSigner.withinSkew(issuedAt, skewSeconds)) return Optional.empty();

            String signed = parts[0] + "|" + parts[1] + "|" + parts[2] + "|" + parts[3];
            if (!MessageSigner.matches(signed, parts[4], secret)) return Optional.empty();

            // A backend names its own platform, so it never reaches a caller unchecked.
            if (!NAME.matcher(parts[1]).matches()) return Optional.empty();

            String version = MessageSigner.decodeField(parts[2]);
            if (version == null || version.length() > MAX_VERSION_LENGTH) version = "unknown";

            return Optional.of(new HelloMessage(Platform.from(parts[1]), version, issuedAt));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return platform + " (PAL " + palVersion + ")";
    }
}
