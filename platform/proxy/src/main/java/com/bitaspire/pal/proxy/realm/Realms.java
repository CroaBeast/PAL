package com.bitaspire.pal.proxy.realm;

import com.bitaspire.pal.wire.Realm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Locale;

/** Proxy-side routing: which realm a server name stands for. */
public final class Realms {

    private Realms() {
    }

    @NotNull
    public static Realm fromTarget(
            @NotNull String target,
            @NotNull String auth,
            @NotNull String lobby,
            @NotNull String fallback
    ) {
        if (target.equalsIgnoreCase(auth)) return Realm.AUTH;
        if (target.equalsIgnoreCase(fallback)) return Realm.LIMBO;
        if (target.equalsIgnoreCase(lobby)) return Realm.LOBBY;

        try {
            Realm realm = Realm.valueOf(target.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
            // AUTO is receive-side only. Without this a server named "auto" would become it,
            // where the old proxy-only enum had no such constant and fell through to LOBBY.
            return realm == Realm.AUTO ? Realm.LOBBY : realm;
        } catch (IllegalArgumentException ignored) {
            return Realm.LOBBY;
        }
    }

    @Nullable
    public static String hostAddress(@Nullable SocketAddress address) {
        if (!(address instanceof InetSocketAddress)) return null;

        InetSocketAddress socket = (InetSocketAddress) address;
        return socket.getAddress() == null ? null : socket.getAddress().getHostAddress();
    }
}
