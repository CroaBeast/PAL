package com.bitaspire.pal.mod.auth;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.util.Collection;
import java.util.UUID;

/**
 * Everything {@link PreAuthGuard} needs to do to a player, for a loader to implement.
 *
 * <p>The guard decides; this moves. Nothing here returns a Minecraft type, because this
 * module is built without Minecraft and is shared by Forge, NeoForge, Fabric and Sponge.
 *
 * <p>Implementations are called from the server thread except where noted: the guard hops
 * through {@link #execute(Runnable)} whenever it is coming back from a database callback.
 */
public interface ModPlayers {

    /** Runs the task on the server thread. Safe to call from any thread. */
    void execute(@NotNull Runnable task);

    boolean isOnline(@NotNull UUID playerId);

    void message(@NotNull UUID playerId, @NotNull String text);

    void kick(@NotNull UUID playerId, @NotNull String reason);

    /** The socket address. The guard prefers the one a proxy forwarded, when there is one. */
    @Nullable
    InetAddress addressOf(@NotNull UUID playerId);

    /** Remembers where the player is, so movement can be undone while they are frozen. */
    void anchor(@NotNull UUID playerId);

    /** Puts the player back on their anchor. Called when a frozen player tries to move. */
    void restore(@NotNull UUID playerId);

    void forget(@NotNull UUID playerId);

    /** Moves the player to a realm's spawn. Ignored when the spawn is disabled. */
    void teleport(@NotNull UUID playerId, @NotNull RealmSpawn spawn);

    /**
     * Applies a realm's effects, after removing every id in {@code managed} so the previous
     * realm's effects do not survive the switch.
     */
    void effects(@NotNull UUID playerId, @NotNull Collection<RealmEffect> effects, @NotNull Collection<String> managed);

    /** Damage is refused by making the player invulnerable rather than by cancelling each hit. */
    void invulnerable(@NotNull UUID playerId, boolean invulnerable);

    /** A loader that has not wired the guard up yet. The guard then decides nothing. */
    ModPlayers NONE = new ModPlayers() {

        @Override public void execute(@NotNull Runnable task) { task.run(); }
        @Override public boolean isOnline(@NotNull UUID playerId) { return false; }
        @Override public void message(@NotNull UUID playerId, @NotNull String text) {}
        @Override public void kick(@NotNull UUID playerId, @NotNull String reason) {}
        @Nullable @Override public InetAddress addressOf(@NotNull UUID playerId) { return null; }
        @Override public void anchor(@NotNull UUID playerId) {}
        @Override public void restore(@NotNull UUID playerId) {}
        @Override public void forget(@NotNull UUID playerId) {}
        @Override public void teleport(@NotNull UUID playerId, @NotNull RealmSpawn spawn) {}

        @Override
        public void effects(@NotNull UUID playerId, @NotNull Collection<RealmEffect> effects, @NotNull Collection<String> managed) {}

        @Override public void invulnerable(@NotNull UUID playerId, boolean invulnerable) {}
    };
}
