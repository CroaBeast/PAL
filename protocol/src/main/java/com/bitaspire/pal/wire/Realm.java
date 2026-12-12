package com.bitaspire.pal.wire;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which role a backend plays for a player the proxy is sending over.
 *
 * <p>{@link #AUTO} only ever appears on the receiving side: a proxy never sends it, a
 * backend falls back to it when the message says nothing usable.
 */
public enum Realm {
    AUTO,
    AUTH,
    LOBBY,
    LIMBO;

    @NotNull
    public static Realm from(@Nullable String value, @NotNull Realm fallback) {
        if (value == null) return fallback;
        for (Realm realm : values())
            if (realm.name().equalsIgnoreCase(value)) return realm;
        return fallback;
    }
}
