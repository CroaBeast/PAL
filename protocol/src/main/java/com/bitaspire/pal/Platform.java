package com.bitaspire.pal;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Every place PAL can run, backends and proxies alike.
 *
 * <p>One list on purpose: a proxy has to name the platform a backend reported, and a
 * backend has to name the proxy in front of it. Two enums meant translating at the edge
 * and losing anything the other side did not know yet.
 */
public enum Platform {
    BUKKIT,
    SPIGOT,
    PAPER,
    FOLIA,

    FORGE,
    NEOFORGE,
    FABRIC,
    SPONGE,

    VELOCITY,
    BUNGEE,

    UNKNOWN;

    /**
     * True where PAL runs on a mod loader rather than on a Bukkit server. Sponge counts:
     * it is a plugin API, but it sits on the same modded stack and PAL ships it out of
     * {@code :platform:mod} with the same config, messages and pre-auth guard.
     */
    public boolean isModded() {
        return this == FORGE || this == NEOFORGE || this == FABRIC || this == SPONGE;
    }

    public boolean isProxy() {
        return this == VELOCITY || this == BUNGEE;
    }

    @NotNull
    public static Platform from(@Nullable String value) {
        if (value == null) return UNKNOWN;
        for (Platform platform : values())
            if (platform.name().equals(value)) return platform;
        return UNKNOWN;
    }
}
