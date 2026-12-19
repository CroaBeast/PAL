package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/** Data only. On Bukkit it is loaded by {@code TwoFactorOptionsLoader} from security.yml. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class TwoFactorOptions {

    private final boolean enabled;
    private final boolean totp;
    private final boolean backupCodes;
    @NotNull private final String requiredPermission;
    @NotNull private final String issuer;
    private final int digits;
    private final int periodSeconds;
    private final int window;
    private final int backupCodeAmount;
    private final int maxAttempts;

    @NotNull
    public static TwoFactorOptions defaults() {
        return new TwoFactorOptions(false, true, true, "pal.security.2fa.required",
                "PAL", 6, 30, 1, 8, 5);
    }
}
