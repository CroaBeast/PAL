package com.bitaspire.pal.proxy.connection;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects several distinct players arriving from the same IP, which in practice
 * means there is a NAT or a tunnel in front of the proxy and that the IPs
 * reales no estan llegando.
 */
public final class SharedAddressMonitor {

    private final Map<String, Set<String>> namesByAddress = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final int threshold;

    public SharedAddressMonitor(int threshold) {
        this.threshold = threshold;
    }

    /**
     * @return the warning to log the first time an IP crosses the threshold, or null.
     */
    @Nullable
    public String track(@Nullable SocketAddress address, @NotNull String name) {
        if (threshold <= 0) return null;
        if (!(address instanceof InetSocketAddress)) return null;

        InetSocketAddress socketAddress = (InetSocketAddress) address;
        if (socketAddress.getAddress() == null) return null;

        String host = socketAddress.getAddress().getHostAddress();
        Set<String> names = namesByAddress.computeIfAbsent(host, ignored -> ConcurrentHashMap.newKeySet());
        names.add(name.toLowerCase(Locale.ROOT));

        if (names.size() < threshold || !warned.add(host)) return null;

        return names.size() + " different players have connected from " + host + ". "
                + "The real client IPs are not reaching the proxy: PAL is seeing the address of a NAT, tunnel or "
                + "reverse proxy. Enable PROXY protocol on the upstream and set haproxy-protocol (Velocity) or "
                + "proxy_protocol (BungeeCord) to true, otherwise per-IP throttling, bans and session IP binding "
                + "all apply to every player at once.";
    }

    public void clear() {
        namesByAddress.clear();
        warned.clear();
    }
}
