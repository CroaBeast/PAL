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

    /**
     * Read only by the platforms that carry a login mixin: the mod loaders and Sponge.
     * Bukkit cannot ask a connection for encryption, so its proof comes from online-mode,
     * FastLogin or the proxy, and this is ignored there.
     */
    private final DetectMode detectMode;

    /**
     * How long the login gate may wait for a first-time name lookup, in milliseconds.
     *
     * <p>{@link DetectMode#LOOKUP} answers from memory, so without this a name nobody has
     * looked up yet takes the password path once and is only challenged on the join after
     * it. A premium player joining a server for the first time would have to register with
     * a password and reconnect, which is exactly what the premium path exists to avoid.
     *
     * <p>The wait happens on the login thread, so it is a cap rather than a deadline: the
     * lookup that misses it still fills the cache for the next join, and the connection
     * takes the password path it would have taken anyway. 0 disables the wait.
     */
    private final int detectLookupWaitMillis;

    private final boolean autoRegister;
    private final boolean autoRegisterPassword;
    private final int autoRegisterPasswordLength;
    private final boolean autoRegisterShowPassword;

    private final boolean offlineAccountsEnabled;
    private final String premiumNameConflictPolicy;

    private final boolean floodgateEnabled;
    private final boolean bedrockAutoLogin;
    private final boolean linkedBedrockAutoLogin;
    private final boolean trustLinkedName;

    /** Read only by Bukkit. */
    private final boolean usePremiumUuid;

    @NotNull
    static PremiumOptions defaults() {
        return new PremiumOptions(true, IdentityMode.HYBRID,
                true, false, true,
                true, 1440, 5000, false, true, "OFFLINE_LOGIN",
                true, true, true,
                DetectMode.LOOKUP, 2000, true, true, 16, true,
                true, "ASK",
                true, true, false, false, true);
    }

    /**
     * How a platform with a login gate decides which connections are asked for encryption so
     * Mojang can verify them.
     *
     * <p>Only the platforms that can actually ask read this: the mod loaders and Sponge, which
     * carry a mixin on vanilla's login handler. Bukkit has no such hook, so its proof comes
     * from {@code online-mode}, FastLogin or the proxy, and this setting does not apply there.
     *
     * <p>None of these treat a name lookup as ownership. The proof is always the handshake;
     * the lookup, where it is used at all, only picks which path the connection takes.
     */
    public enum DetectMode {

        /**
         * Ask only names already stored as premium. A player who has never been marked has to
         * register with a password and run {@code /premium} before the gate knows them.
         */
        KNOWN_NAMES,

        /**
         * Ask every connection. One join, no commands, and the only mode that needs nothing
         * from Mojang before the handshake.
         *
         * <p>A connection that cannot complete the handshake is dropped by vanilla, and the
         * login phase has no way back once encryption was requested, so an offline player is
         * kicked rather than asked for a password. Sound only where offline accounts are not
         * expected, which is what {@link IdentityMode#PREMIUM_ONLY} means.
         */
        ALL,

        /**
         * Ask the names a cached Mojang lookup says are paid accounts, and let the rest take
         * the password path.
         *
         * <p>The gate runs on the netty login thread and must not block, so the lookup never
         * happens there: an unknown name takes the offline path once while the answer is
         * fetched in the background, and the next join is challenged.
         */
        LOOKUP;

        /**
         * @param value a configured name, in any case, with '-' accepted for '_'
         * @return the mode, or {@link #LOOKUP} when the value is missing or unknown
         */
        public static DetectMode from(String value) {
            if (value == null) return LOOKUP;

            try {
                return valueOf(value.trim().toUpperCase().replace('-', '_'));
            } catch (IllegalArgumentException ignored) {
                return LOOKUP;
            }
        }

        /**
         * {@link IdentityMode#PREMIUM_ONLY} has no offline path to protect, so every
         * connection is asked regardless of what was configured. That is also what keeps
         * PREMIUM_ONLY from behaving exactly like HYBRID, which it did while the gate only
         * ever looked at stored names.
         */
        public DetectMode resolve(IdentityMode identity) {
            return identity == IdentityMode.PREMIUM_ONLY ? ALL : this;
        }
    }
}
