package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/**
 * What PAL says about itself once it is up, so an operator can tell from the console how
 * logins are going to be treated. Bukkit and the mod loaders print the same lines.
 *
 * <p>Nothing here may include the database password or the bridge secret.
 */
@UtilityClass
public class StartupLog {

    /**
     * Where an operator goes when PAL does not behave: the same invite is printed by every
     * platform, backend and proxy alike.
     */
    public final String DISCORD =
            "PAL support: join our Discord for help and updates - https://discord.gg/DC4Gqj3y5V";

    public void summary(@NotNull PALHost host, @NotNull PALApi api) {
        BridgeOptions bridge = host.loadBridgeOptions();
        SessionOptions sessions = host.loadSessionOptions();
        PremiumOptions premium = host.loadPremiumOptions();
        AuthOptions auth = host.loadAuthOptions();

        host.getLogger().info("PAL storage: " + api.getStorageService().getType());
        host.getLogger().info("PAL bridge: " + (bridge.isEnabled()
                ? bridge.getMode() + ", auth server '" + bridge.getAuthServer() + "', " + bridge.getServers() + " server(s)"
                : "disabled, this server authenticates on its own"));
        host.getLogger().info("PAL sessions: " + (sessions.isEnabled()
                ? sessions.getMinutes() + "m, bind-ip=" + sessions.isBindIp() + ", bind-name=" + sessions.isBindName()
                : "disabled, every join asks for the password again"));
        host.getLogger().info("PAL premium: auto-login=" + premium.isPremiumAutoLogin()
                + ", bedrock=" + premium.isBedrockAutoLogin()
                + ", offline accounts=" + premium.isOfflineAccountsEnabled()
                + ", registration=" + auth.isRegistration());
        host.getLogger().info(DISCORD);
    }
}
