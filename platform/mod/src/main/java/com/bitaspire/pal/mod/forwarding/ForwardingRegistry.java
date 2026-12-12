package com.bitaspire.pal.mod.forwarding;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Holds a verified forwarded identity between the moment it arrives and the moment a
 * loader's join handling can use it, by username. Mirrors {@link com.bitaspire.pal.mod.login.PremiumLogin}
 * on purpose: same TTL, same consume-on-read, same reasoning &mdash; a caller that never
 * reads an entry fails closed instead of leaking it into some later, unrelated connection.
 */
@UtilityClass
public class ForwardingRegistry {

    private final long ENTRY_TTL_MILLIS = 300_000L;
    /** Handshake to login start is one round trip; a minute is generous, not a leak risk. */
    private final long CONNECTION_ENTRY_TTL_MILLIS = 60_000L;

    private final Map<String, Entry> pending = new ConcurrentHashMap<>();
    /**
     * Legacy forwarding has no username to key by until the login packet arrives, so it is
     * stashed by the raw connection object first ({@link net.minecraft.network.Connection}
     * does not override equals/hashCode, so identity is exactly what this needs) and moved
     * into {@link #pending} the moment a loader's login mixin learns the name.
     */
    private final Map<Object, Entry> byConnection = new ConcurrentHashMap<>();

    private volatile boolean legacyEnabled = false;

    public void enableLegacy(boolean enabled) {
        legacyEnabled = enabled;
    }

    public boolean isLegacyEnabled() {
        return legacyEnabled;
    }

    public void remember(@NotNull String username, @NotNull ForwardedIdentity identity) {
        prune(pending);
        pending.put(key(username), new Entry(identity, System.currentTimeMillis()));
    }

    @NotNull
    public Optional<ForwardedIdentity> take(@NotNull String username) {
        return consume(pending.remove(key(username)), ENTRY_TTL_MILLIS);
    }

    public void rememberByConnection(@NotNull Object connection, @NotNull ForwardedIdentity identity) {
        prune(byConnection);
        byConnection.put(connection, new Entry(identity, System.currentTimeMillis()));
    }

    @NotNull
    public Optional<ForwardedIdentity> takeByConnection(@NotNull Object connection) {
        return consume(byConnection.remove(connection), CONNECTION_ENTRY_TTL_MILLIS);
    }

    @NotNull
    private Optional<ForwardedIdentity> consume(@Nullable Entry entry, long ttlMillis) {
        if (entry == null) return Optional.empty();

        return System.currentTimeMillis() - entry.rememberedAt <= ttlMillis
                ? Optional.of(entry.identity)
                : Optional.empty();
    }

    private void prune(@NotNull Map<?, Entry> entries) {
        long oldest = System.currentTimeMillis() - ENTRY_TTL_MILLIS;

        Iterator<Entry> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().rememberedAt < oldest) iterator.remove();
        }
    }

    @NotNull
    private String key(@NotNull String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    private static final class Entry {

        @NotNull
        private final ForwardedIdentity identity;

        private final long rememberedAt;

        private Entry(@NotNull ForwardedIdentity identity, long rememberedAt) {
            this.identity = identity;
            this.rememberedAt = rememberedAt;
        }
    }
}
