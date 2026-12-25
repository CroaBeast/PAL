package com.bitaspire.pal.auth;

import com.bitaspire.pal.account.PALAccount;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What came back from registering an account for a connection Mojang already verified.
 *
 * <p>The password is in the clear on purpose and only here: this is the one moment it can
 * be shown, because nothing stores it. Whoever receives this either puts it in front of
 * the player now or loses it, which is exactly the intent.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class VerifiedRegistration {

    /** Null when the account could not be created. */
    @Nullable
    private final PALAccount account;

    /**
     * Null when nothing was generated: either the account already existed, or
     * {@code premium.auto-register.generate-password} is off.
     */
    @Nullable
    private final String password;

    public boolean isSuccessful() {
        return account != null;
    }

    @NotNull
    public static VerifiedRegistration of(@NotNull PALAccount account, @Nullable String password) {
        return new VerifiedRegistration(account, password);
    }

    @NotNull
    public static VerifiedRegistration failed() {
        return new VerifiedRegistration(null, null);
    }
}
