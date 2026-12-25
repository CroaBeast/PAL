package com.bitaspire.pal.proxy;

import com.bitaspire.pal.proxy.bridge.ProxyBridgeConfig;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * What the addon says about itself on startup, so an operator can tell from the console
 * how PAL is going to treat connections. Velocity and BungeeCord print the same lines.
 *
 * <p>Nothing here may include the Redis URI, the database password or the bridge secret.
 */
@UtilityClass
public class StartupLog {

    /**
     * Where an operator goes when PAL does not behave: the same invite the backends print.
     */
    public final String DISCORD =
            "PAL support: join our Discord for help and updates - https://discord.gg/DC4Gqj3y5V";

    @NotNull
    public List<String> summary(@NotNull ProxyBridgeConfig config) {
        List<String> lines = new ArrayList<>();

        lines.add("PAL bridge: " + (config.isEnabled() ? config.getMode() + " (" + storage(config) + ")" : "disabled"));
        lines.add("PAL routing: auth='" + config.getAuthServer() + "', lobby='" + config.getLobbyServer()
                + "', fallback='" + config.getFallbackServer() + "', failover=" + config.isFailover()
                + ", remember-target=" + config.isRememberTarget());
        lines.add("PAL guard: auth-required=" + config.isAuthRequired() + ", strict=" + config.isStrict()
                + ", auto-login=" + config.isProxyAutoLogin()
                + " (premium=" + config.isPremiumAuto() + ", bedrock=" + config.isBedrockAuto() + ")"
                + ", sessions=" + config.getSessionMinutes() + "m, bind-ip=" + config.isBindIp());

        return lines;
    }

    @NotNull
    private String storage(@NotNull ProxyBridgeConfig config) {
        if (config.isRedis()) return "prefix " + config.getRedisPrefix() + ", channel " + config.getRedisChannel();
        if (config.isMemory()) return "this proxy only";

        return config.getDatabaseType() == ProxyBridgeConfig.DatabaseType.SQLITE
                ? config.getDatabaseSqliteFile() + ", tables " + config.getDatabaseTablePrefix()
                : config.getDatabaseType() + " " + config.getDatabaseHost() + ":" + config.getDatabasePort()
                + "/" + config.getDatabaseName() + ", tables " + config.getDatabaseTablePrefix()
                + ", poll " + config.getDatabasePollSeconds() + "s";
    }
}
