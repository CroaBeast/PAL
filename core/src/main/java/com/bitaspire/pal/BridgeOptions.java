package com.bitaspire.pal;

import com.bitaspire.pal.bridge.BridgeService;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Data only. On Bukkit it is loaded by {@code BridgeOptionsLoader} from bridge.yml. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class BridgeOptions {

    private final boolean enabled;
    @NotNull private final BridgeService.Mode mode;
    private final int servers;
    private final boolean sqliteAdvice;
    private final int sqliteCap;
    @NotNull private final String authServer;
    private final boolean requireSecret;
    @NotNull private final String secret;
    @NotNull private final String redisUri;
    @NotNull private final String redisPrefix;
    @NotNull private final String redisChannel;
    private final boolean backendGuard;
    @NotNull private final Set<String> proxyAddresses;

    @NotNull
    static BridgeOptions defaults() {
        return new BridgeOptions(false, BridgeService.Mode.DISABLED, 1, true, 4, "auth",
                true, "change-me", "redis://localhost:6379/0", "pal:", "pal:auth",
                false, new HashSet<>(Arrays.asList("127.0.0.1", "::1")));
    }
}
