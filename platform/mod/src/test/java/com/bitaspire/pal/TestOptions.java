package com.bitaspire.pal;

import com.bitaspire.pal.identity.IdentityMode;

/**
 * {@link PremiumOptions} for tests in other packages. It lives here because the
 * constructor is package-private, which is also why the mod module builds its options
 * from this package rather than from {@code com.bitaspire.pal.mod}.
 */
public final class TestOptions {

    private TestOptions() {
    }

    public static PremiumOptions premium(boolean enabled, boolean autoLogin, boolean upgradeOffline) {
        return new PremiumOptions(
                enabled, IdentityMode.HYBRID,
                false, false, false,
                true, 1440, 5000, false, true, "OFFLINE_LOGIN",
                autoLogin, upgradeOffline, true,
                true, "ASK",
                false, true);
    }

    public static PremiumOptions disabled() {
        return premium(false, false, false);
    }

    public static PremiumOptions defaults() {
        return premium(true, true, true);
    }
}
