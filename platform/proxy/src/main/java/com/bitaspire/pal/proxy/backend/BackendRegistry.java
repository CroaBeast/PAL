package com.bitaspire.pal.proxy.backend;

import com.bitaspire.pal.Platform;
import com.bitaspire.pal.wire.HelloMessage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** What each backend reported over {@code pal:hello}, keyed by the name the proxy knows it as. */
public final class BackendRegistry {

    private final Map<String, HelloMessage> backends = new ConcurrentHashMap<>();

    /**
     * Decodes an announcement and stores it.
     *
     * @param onFirstReport called only when the server was unknown or changed platform, so
     *                      a restarting backend does not reprint on every join
     * @return true when the payload was a valid announcement
     */
    public boolean accept(
            @NotNull String server,
            byte[] payload,
            @NotNull String secret,
            int skewSeconds,
            @NotNull BiConsumer<String, HelloMessage> onFirstReport
    ) {
        Optional<HelloMessage> decoded = HelloMessage.decode(payload, secret, skewSeconds);
        if (!decoded.isPresent()) return false;

        HelloMessage hello = decoded.get();
        HelloMessage previous = backends.put(key(server), hello);
        if (previous == null || previous.getPlatform() != hello.getPlatform())
            onFirstReport.accept(server, hello);

        return true;
    }

    @Nullable
    public HelloMessage get(@NotNull String server) {
        return backends.get(key(server));
    }

    /** UNKNOWN also covers a server that never announced itself, not only an unrecognised name. */
    @NotNull
    public Platform platform(@NotNull String server) {
        HelloMessage hello = get(server);
        return hello == null ? Platform.UNKNOWN : hello.getPlatform();
    }

    public boolean isModded(@NotNull String server) {
        return platform(server).isModded();
    }

    @NotNull
    public Map<String, HelloMessage> asMap() {
        return Collections.unmodifiableMap(backends);
    }

    public void clear() {
        backends.clear();
    }

    @NotNull
    private static String key(@NotNull String server) {
        return server.toLowerCase(Locale.ROOT);
    }
}
