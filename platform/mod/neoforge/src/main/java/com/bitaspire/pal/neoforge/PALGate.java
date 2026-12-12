package com.bitaspire.pal.neoforge;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.mod.auth.PreAuthGuard;
import com.bitaspire.pal.mod.auth.Restriction;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the mixins ask, so they stay three lines each.
 *
 * <p>Everything here is safe to call from the netty thread: the guard only reads memory,
 * and anything that touches the player goes through {@link NeoForgePlayers}, which hops to
 * the server thread on its own.
 */
public final class PALGate {

    @Nullable
    private static volatile NeoForgePlayers players;

    private PALGate() {
    }

    static void bind(@Nullable NeoForgePlayers value) {
        players = value;
    }

    @Nullable
    private static PreAuthGuard guard() {
        PALModHost host = PALNeoForgeMod.getHost();
        return host == null ? null : host.getGuard();
    }

    /** @return true when the action has to be dropped */
    public static boolean blocks(@NotNull ServerPlayer player, @NotNull Restriction restriction) {
        PreAuthGuard guard = guard();
        return guard != null && guard.blocks(player.getUUID(), restriction);
    }

    public static boolean blocksCommand(@NotNull ServerPlayer player, @NotNull String command) {
        PreAuthGuard guard = guard();
        return guard != null && guard.blocksCommand(player.getUUID(), command);
    }

    /**
     * Movement is the one that cannot simply be dropped: the client has already moved, so
     * a refusal has to put them back.
     */
    public static boolean blocksMove(@NotNull ServerPlayer player, double x, double y, double z) {
        PreAuthGuard guard = guard();
        NeoForgePlayers current = players;
        if (guard == null || current == null) return false;
        if (!current.moved(player.getUUID(), x, y, z)) return false;
        if (!guard.blocks(player.getUUID(), Restriction.MOVEMENT)) return false;

        guard.restore(player.getUUID());
        return true;
    }
}
