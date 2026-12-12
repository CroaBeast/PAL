package com.bitaspire.pal.mod.auth;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A potion effect a realm keeps on an unauthenticated player, as an id and a level.
 *
 * <p>Written as {@code blindness;1} or {@code minecraft:slowness;5} in the config: the
 * level is separated with a semicolon because the id already uses the colon. The
 * namespace is optional and defaults to {@code minecraft}.
 */
@Getter
@EqualsAndHashCode
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class RealmEffect {

    /** {@code minecraft:blindness}. */
    @NotNull
    private final String id;

    /** 1 is the level the game shows as I, which is amplifier 0. */
    private final int level;

    @Nullable
    public static RealmEffect parse(@NotNull String entry) {
        String[] parts = entry.trim().split("[;,]", -1);
        if (parts.length == 0) return null;

        String name = parts[0].trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) return null;
        if (name.indexOf(':') < 0) name = "minecraft:" + name;

        int level = 1;
        if (parts.length > 1) {
            try {
                level = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException ignored) {
                level = 1;
            }
        }

        return new RealmEffect(name, Math.max(1, level));
    }

    /** What the game calls the level: one below the human-facing number. */
    public int getAmplifier() {
        return level - 1;
    }
}
