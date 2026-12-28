package com.bitaspire.pal.mod.login;

import lombok.experimental.UtilityClass;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Decides, by name, whether a connection is asked for encryption so Mojang can verify it,
 * and remembers which names went through that handshake.
 *
 * <p>It lives outside the mixin on purpose: mixin classes are merged into Minecraft's own
 * classes and cannot reliably hold state of their own.
 */
@UtilityClass
public class PremiumLogin {

    /**
     * A challenged name is only interesting between the login gate saying yes and the
     * player reaching the join event. Minutes rather than seconds because a slow world
     * load sits in that window, and the entry costs nothing.
     */
    private final long CHALLENGE_TTL_MILLIS = 300_000L;

    // With nothing configured, everyone goes through the offline flow (password).
    private volatile Predicate<String> gate = username -> false;

    private final Map<String, Long> challenged = new ConcurrentHashMap<>();

    public void gate(Predicate<String> gate) {
        PremiumLogin.gate = gate;
        challenged.clear();
    }

    /**
     * Called from the netty thread during login. It must be fast and must not block:
     * no HTTP lookups in here.
     */
    public boolean requiresEncryption(String username) {
        // A new hello voids the proof of an earlier connection, which an unchallenged retry must not inherit.
        challenged.remove(key(username));
        if (!gate.test(username)) return false;

        prune();
        challenged.put(key(username), System.currentTimeMillis());
        return true;
    }

    /**
     * Whether this name got in through vanilla's encryption handshake, which only
     * completes when Mojang confirms the session. That is the proof the identity resolver
     * needs, and the only one a modded server can produce without calling Mojang from the
     * login thread.
     *
     * <p>Consumed on read: asking twice answers false the second time, so a caller that
     * loses track fails closed and falls back to a password.
     */
    public boolean wasVerified(String username) {
        Long challengedAt = challenged.remove(key(username));
        return challengedAt != null && System.currentTimeMillis() - challengedAt <= CHALLENGE_TTL_MILLIS;
    }

    private void prune() {
        long oldest = System.currentTimeMillis() - CHALLENGE_TTL_MILLIS;

        Iterator<Map.Entry<String, Long>> entries = challenged.entrySet().iterator();
        while (entries.hasNext()) {
            if (entries.next().getValue() < oldest) entries.remove();
        }
    }

    private String key(String username) {
        return username.toLowerCase(Locale.ROOT);
    }
}
