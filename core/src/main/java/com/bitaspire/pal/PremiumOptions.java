package com.bitaspire.pal;

import com.bitaspire.pal.identity.IdentityMode;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/**
 * Data only. On Bukkit it is loaded by {@code PremiumOptionsLoader} from premium.yml.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class PremiumOptions {

    private final boolean enabled;
    private final IdentityMode mode;

    private final boolean fastLoginEnabled;
    private final boolean fastLoginRequired;
    private final boolean fastLoginAutoDetect;

    private final boolean nativeResolverEnabled;
    private final int nativeCacheMinutes;
    private final int nativeTimeoutMillis;
    private final boolean trustNameLookup;
    private final boolean bukkitOnlineModeProof;
    private final String mojangErrorFallback;

    private final boolean premiumAutoLogin;
    private final boolean upgradeOfflineOnVerifiedPremium;
    private final boolean protectPremiumNameFromOffline;

    private final boolean offlineAccountsEnabled;
    private final String premiumNameConflictPolicy;

    private final boolean floodgateEnabled;
    private final boolean bedrockAutoLogin;

    @NotNull
    static PremiumOptions defaults() {
        return new PremiumOptions(true, IdentityMode.HYBRID,
                true, false, true,
                true, 1440, 5000, false, true, "OFFLINE_LOGIN",
                true, true, true,
                true, "ASK",
                true, true);
    }
}
