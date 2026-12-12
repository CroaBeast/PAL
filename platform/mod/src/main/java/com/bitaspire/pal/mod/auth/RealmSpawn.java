package com.bitaspire.pal.mod.auth;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/**
 * Where a realm puts a player, as plain numbers and a dimension id.
 *
 * <p>No Minecraft types on purpose: this module is built without them, so the loader turns
 * {@link #getWorld()} into whatever its version calls a level key.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class RealmSpawn {

    private static final RealmSpawn DISABLED =
            new RealmSpawn(false, "", 0.0D, 64.0D, 0.0D, 0.0F, 0.0F);

    private final boolean enabled;

    /** A dimension id such as {@code minecraft:overworld}. Empty means the player's own. */
    @NotNull
    private final String world;

    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    @NotNull
    public static RealmSpawn disabled() {
        return DISABLED;
    }

    @NotNull
    public static RealmSpawn of(
            boolean enabled, @NotNull String world,
            double x, double y, double z, float yaw, float pitch
    ) {
        return new RealmSpawn(enabled, world.trim(), x, y, z, yaw, pitch);
    }
}
