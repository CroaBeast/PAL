package com.bitaspire.pal.mod.login;

import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.identity.IdentityRequest;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Whether a name belongs to a paid Mojang account, answered without leaving memory.
 *
 * <p>{@code PremiumOptions.DetectMode.LOOKUP} needs that answer inside the login gate, which
 * runs on the login thread where nothing may block for long. A name nobody has asked about
 * yet is therefore waited on for a bounded time
 * ({@code premium.detect.lookup-wait-ms}), because the alternative is that a premium player
 * joining for the first time is sent down the password path and only challenged on the join
 * after it. A lookup that misses the cap is not lost: it keeps running, fills the cache for
 * the next join, and this connection takes the password path meanwhile.
 *
 * <p>The answer only decides which path a connection takes. It is never proof of anything:
 * ownership still comes from the encryption handshake, so a name that exists on Mojang
 * earns a challenge rather than an account.
 */
public final class PremiumNameCache {

    private final Map<String, Entry> answers = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Boolean>> inFlight = new ConcurrentHashMap<>();

    private final PALApi api;
    private final long ttlMillis;
    private final long waitMillis;

    public PremiumNameCache(@NotNull PALApi api, int cacheMinutes, int lookupWaitMillis) {
        this.api = api;
        this.ttlMillis = TimeUnit.MINUTES.toMillis(Math.max(1, cacheMinutes));
        this.waitMillis = Math.max(0, lookupWaitMillis);
    }

    /**
     * @return true when a lookup says this name is a paid account. An unknown or stale name
     *         is looked up now, waited on for at most the configured cap, and answers false
     *         if the answer did not arrive in time.
     */
    public boolean isPremium(@NotNull String name) {
        String key = name.toLowerCase(Locale.ROOT);
        Entry entry = answers.get(key);

        if (entry != null && !entry.isStale(ttlMillis)) return entry.premium;

        CompletableFuture<Boolean> pending = resolve(key, name);
        if (waitMillis == 0) return false;

        try {
            return Boolean.TRUE.equals(pending.get(waitMillis, TimeUnit.MILLISECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ignored) {
            // Timed out, or the lookup failed. Either way this connection takes the
            // password path and the answer, if it arrives, is there for the next join.
            return false;
        }
    }

    public void clear() {
        answers.clear();
        inFlight.clear();
    }

    /** One lookup per name at a time: everyone waiting on it waits on the same answer. */
    @NotNull
    private CompletableFuture<Boolean> resolve(@NotNull String key, @NotNull String name) {
        return inFlight.computeIfAbsent(key, ignored -> {
            CompletableFuture<Boolean> answer = new CompletableFuture<>();

            api.getPremiumService()
                    .resolveIdentity(IdentityRequest.of(name, null))
                    .whenComplete((identity, error) -> {
                        inFlight.remove(key);

                        boolean premium = error == null && identity != null && identity.isPremiumNameExists();
                        if (error == null && identity != null)
                            answers.put(key, new Entry(premium, System.currentTimeMillis()));

                        answer.complete(premium);
                    });

            return answer;
        });
    }

    private static final class Entry {

        private final boolean premium;
        private final long resolvedAt;

        private Entry(boolean premium, long resolvedAt) {
            this.premium = premium;
            this.resolvedAt = resolvedAt;
        }

        private boolean isStale(long ttlMillis) {
            return System.currentTimeMillis() - resolvedAt > ttlMillis;
        }
    }
}
