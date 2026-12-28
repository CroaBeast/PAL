package com.bitaspire.pal.mod.auth;

import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.PremiumOptions;
import com.bitaspire.pal.account.AccountCreateRequest;
import com.bitaspire.pal.account.AccountNameLock;
import com.bitaspire.pal.account.AccountResult;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.auth.AuthSource;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.identity.IdentityRequest;
import com.bitaspire.pal.identity.IdentityResult;
import com.bitaspire.pal.identity.IdentityType;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Logging a player in because Mojang vouched for them, rather than because they typed a
 * password. The same decisions the Bukkit plugin makes in {@code PreAuthServiceImpl}.
 *
 * <p>Two things this does that a name lookup cannot. It only ever acts on a
 * {@link IdentityResult#isVerified() verified} identity, which on a modded server means
 * the connection went through vanilla's encryption handshake and Mojang confirmed the
 * session. And it matches accounts by <b>UUID</b>, not by name: a Mojang UUID never
 * changes, so a player who renamed still lands on the account they already had, and the
 * stored name is moved over to the new one.
 *
 * <p>Built without Minecraft like the rest of this module, so it is unit tested without
 * any loader.
 */
public final class PremiumFlow {

    private final PALApi api;
    private final Supplier<PremiumOptions> options;
    private final BooleanSupplier loginGateEnabled;
    private final Consumer<String> premiumNameAdded;
    private final Consumer<String> premiumNameRemoved;
    private final Logger logger;

    /**
     * @param loginGateEnabled whether the login mixin is allowed to ask for encryption at
     *                         all. Without it there is no way to verify anyone, so nothing
     *                         here may send a player away to be verified.
     */
    public PremiumFlow(
            @NotNull PALApi api,
            @NotNull Supplier<PremiumOptions> options,
            @NotNull BooleanSupplier loginGateEnabled,
            @NotNull Consumer<String> premiumNameAdded,
            @NotNull Consumer<String> premiumNameRemoved,
            @NotNull Logger logger
    ) {
        this.api = api;
        this.options = options;
        this.loginGateEnabled = loginGateEnabled;
        this.premiumNameAdded = premiumNameAdded;
        this.premiumNameRemoved = premiumNameRemoved;
        this.logger = logger;
    }

    /**
     * @param current  the account stored under the name they joined with, when there is one
     * @param verified whether this connection was proved by the vanilla login handshake
     */
    @NotNull
    public CompletionStage<Result> attempt(
            @NotNull UUID playerId,
            @NotNull String name,
            @NotNull Optional<PALAccount> current,
            @Nullable InetAddress address,
            boolean verified
    ) {
        PremiumOptions premium = options.get();
        if (!premium.isEnabled() || premium.getMode() == IdentityMode.OFFLINE_ONLY) return none();

        IdentityRequest request = IdentityRequest.builder()
                .name(name)
                .uniqueId(playerId)
                .address(address)
                // What the resolver calls online-mode is "this connection was verified by
                // the vanilla protocol", which is per player here rather than per server.
                .serverOnlineMode(verified)
                .build();

        return api.getPremiumService().resolveIdentity(request)
                .thenCompose(identity -> autoLogin(current, address, identity, premium));
    }

    @NotNull
    private CompletionStage<Result> autoLogin(
            @NotNull Optional<PALAccount> current,
            @Nullable InetAddress address,
            @NotNull IdentityResult identity,
            @NotNull PremiumOptions premium
    ) {
        // Verified and auto-login allowed. A name that merely exists on Mojang is not
        // ownership, and never reaches this point.
        if (!identity.isAutoLoginEligible()) return renamedElsewhere(identity, premium);
        if (identity.getUniqueId() == null || identity.getName() == null) return none();

        PALAccount.Type type = accountType(identity.getType());
        if (type == PALAccount.Type.UNKNOWN || !autoLoginEnabled(premium, type)) return none();

        if (current.isPresent()) {
            PALAccount account = current.get();
            if (matches(account, type, identity.getUniqueId())) return session(account, address);
            if (canUpgrade(account, type, identity, premium)) return upgrade(account, identity, address);
        }

        return api.getAccountService().findById(identity.getUniqueId()).thenCompose(existing -> {
            if (!existing.isPresent()) return create(type, identity, address);

            PALAccount account = existing.get();
            if (account.getType() != type) return none();

            // Somebody else is already registered under the name they renamed into, and
            // nothing above was allowed to take it from them. Renaming on top of that
            // would collide on the name, so this connection owes a password instead.
            if (current.isPresent() && !current.get().getUniqueId().equals(account.getUniqueId())) {
                logger.warning("Cannot move the PAL account of " + account.getName()
                        + " to " + identity.getName() + ": another account already holds that name.");
                return none();
            }

            return rename(account, identity.getName()).thenCompose(renamed -> session(renamed, address));
        });
    }

    /**
     * The case a name-keyed login gate cannot see coming.
     *
     * <p>The gate only asks for encryption from names it has stored, so a player who
     * renamed arrives under a name it has never heard of, is never challenged, and lands
     * here unverified. But the identity lookup that just ran already told us which Mojang
     * UUID owns the new name, and if that UUID is one of our premium accounts, the owner
     * renamed.
     *
     * <p>So the gate is armed for the new name and they are sent back to reconnect. The
     * next connection is challenged, Mojang decides it, and the account is found by UUID
     * and renamed. Arming it also locks the name: somebody who does not own it now fails
     * vanilla's own handshake instead of getting a password prompt.
     *
     * <p>Only when the stored name actually differs, which is what keeps a server that
     * cannot verify anyone from bouncing the same player forever.
     */
    @NotNull
    private CompletionStage<Result> renamedElsewhere(
            @NotNull IdentityResult identity,
            @NotNull PremiumOptions premium
    ) {
        if (!identity.isPremiumNameExists() || identity.getUniqueId() == null) return none();
        if (identity.getName() == null || !premium.isPremiumAutoLogin()) return none();
        if (!loginGateEnabled.getAsBoolean()) return none();

        return api.getAccountService().findById(identity.getUniqueId()).thenApply(existing -> {
            if (!existing.isPresent()) return Result.none();

            PALAccount account = existing.get();
            if (account.getType() != PALAccount.Type.PREMIUM) return Result.none();
            if (account.getName().equalsIgnoreCase(identity.getName())) return Result.none();

            premiumNameAdded.accept(identity.getName());
            logger.info("PAL account " + account.getName() + " appears to have been renamed to "
                    + identity.getName() + "; asking them to reconnect so Mojang can confirm it.");
            return Result.reconnect();
        });
    }

    /**
     * The account is theirs and the name on it is stale, so the name moves: the record,
     * the name lock that keeps anyone else from registering it, and the in-memory set the
     * login gate reads.
     */
    @NotNull
    private CompletionStage<PALAccount> rename(@NotNull PALAccount account, @NotNull String name) {
        if (account.getName().equals(name)) return CompletableFuture.completedFuture(account);

        PALAccount renamed = new RenamedAccount(account, name);
        String previous = account.getName();

        return api.getAccountService().findLockByName(name).thenCompose(held -> {
            if (held.isPresent() && !held.get().belongsTo(account.getUniqueId())) {
                logger.warning("Could not rename PAL account " + previous + " to " + name
                        + ": another name lock holds that name.");
                return CompletableFuture.completedFuture(account);
            }

            return api.getAccountService().update(renamed)
                    .thenCompose(result -> {
                        if (result.getType() != AccountResult.Type.SUCCESS) {
                            logger.warning("Could not rename PAL account " + previous + " to " + name + ".");
                            return CompletableFuture.completedFuture(account);
                        }

                        return api.getAccountService().unlockName(previous)
                                .thenCompose(ignored -> api.getAccountService().lockName(lock(renamed)))
                                .thenApply(ignored -> {
                                    premiumNameRemoved.accept(previous);
                                    premiumNameAdded.accept(name);
                                    logger.info("PAL account " + previous + " is now known as " + name + ".");
                                    return renamed;
                                });
                    });
        });
    }

    /**
     * An offline account becomes premium only when Mojang verified this very connection.
     * The password goes with the old account, which is the point: from here on the name is
     * theirs by ownership rather than by whoever registered it first.
     */
    private boolean canUpgrade(
            @NotNull PALAccount account,
            @NotNull PALAccount.Type type,
            @NotNull IdentityResult identity,
            @NotNull PremiumOptions premium
    ) {
        return type == PALAccount.Type.PREMIUM
                && account.getType() == PALAccount.Type.OFFLINE
                && identity.isVerified()
                && identity.getUniqueId() != null
                && premium.isUpgradeOfflineOnVerifiedPremium();
    }

    @NotNull
    private CompletionStage<Result> upgrade(
            @NotNull PALAccount account,
            @NotNull IdentityResult identity,
            @Nullable InetAddress address
    ) {
        return api.getSessionService().invalidateAsync(account.getUniqueId())
                .thenCompose(ignored -> api.getAccountService().delete(account.getUniqueId()))
                .thenCompose(ignored -> create(PALAccount.Type.PREMIUM, identity, address));
    }

    @NotNull
    private CompletionStage<Result> create(
            @NotNull PALAccount.Type type,
            @NotNull IdentityResult identity,
            @Nullable InetAddress address
    ) {
        String name = identity.getName();
        UUID uniqueId = identity.getUniqueId();
        if (name == null || uniqueId == null) return none();

        AccountCreateRequest request = type == PALAccount.Type.BEDROCK
                ? AccountCreateRequest.bedrock(name, uniqueId, address)
                : AccountCreateRequest.premium(name, uniqueId, address);

        // Same call the Bukkit plugin makes, which is what keeps a generated password and
        // its one-time reveal identical on every platform that owns accounts.
        return api.getAuthService().registerVerified(request, options.get()).thenCompose(registration -> {
            PALAccount account = registration.getAccount();
            if (account == null || !matches(account, type, uniqueId)) return none();

            premiumNameAdded.accept(account.getName());
            return api.getSessionService()
                    .create(account, AuthSource.PREMIUM, address)
                    .thenApply(ignored -> Result.registered(account, registration.getPassword()));
        });
    }

    @NotNull
    private CompletionStage<Result> session(@NotNull PALAccount account, @Nullable InetAddress address) {
        return api.getSessionService()
                .create(account, AuthSource.PREMIUM, address)
                .thenApply(ignored -> Result.loggedIn(account));
    }

    @NotNull
    private AccountNameLock lock(@NotNull PALAccount account) {
        return account.getType() == PALAccount.Type.BEDROCK
                ? AccountNameLock.bedrock(account.getName(), account.getUniqueId(), "PAL")
                : AccountNameLock.premium(account.getName(), account.getUniqueId(), "PAL");
    }

    private boolean autoLoginEnabled(@NotNull PremiumOptions premium, @NotNull PALAccount.Type type) {
        switch (type) {
            case PREMIUM: return premium.isPremiumAutoLogin();
            case BEDROCK: return premium.isBedrockAutoLogin();
            default: return false;
        }
    }

    private boolean matches(@NotNull PALAccount account, @NotNull PALAccount.Type type, @NotNull UUID uniqueId) {
        return account.getType() == type && account.getUniqueId().equals(uniqueId);
    }

    @NotNull
    private PALAccount.Type accountType(@NotNull IdentityType type) {
        switch (type) {
            case JAVA_PREMIUM: return PALAccount.Type.PREMIUM;
            case BEDROCK: return PALAccount.Type.BEDROCK;
            default: return PALAccount.Type.UNKNOWN;
        }
    }

    @Nullable
    private PALAccount accountOf(@NotNull AccountResult result) {
        switch (result.getType()) {
            case SUCCESS:
            case ALREADY_EXISTS:
                return result.getAccount();
            default:
                return null;
        }
    }

    @NotNull
    private static CompletionStage<Result> none() {
        return CompletableFuture.completedFuture(Result.none());
    }

    /** What the guard has to do with the player once the flow is done deciding. */
    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Result {

        private static final Result NONE = new Result(null, false, null);
        private static final Result RECONNECT = new Result(null, true, null);

        /** The account they were logged into, or null when they were not. */
        @Nullable
        private final PALAccount account;
        private final boolean reconnect;

        /**
         * Set only on the join that registered the account, and only when the server shows
         * it. Nothing stores this, so a caller that drops it has thrown it away for good.
         */
        @Nullable
        private final String password;

        @NotNull
        static Result loggedIn(@NotNull PALAccount account) {
            return new Result(account, false, null);
        }

        @NotNull
        static Result registered(@NotNull PALAccount account, @Nullable String password) {
            return new Result(account, false, password);
        }

        /** Nothing applied: they still owe a password. */
        @NotNull
        static Result none() {
            return NONE;
        }

        /** Send them back so the login gate can have Mojang decide this time. */
        @NotNull
        static Result reconnect() {
            return RECONNECT;
        }
    }

    /** The same account under the name they renamed to. The stored type is untouched. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class RenamedAccount implements PALAccount {

        @NotNull private final PALAccount account;
        @NotNull @Getter private final String name;

        @NotNull @Override public UUID getUniqueId() { return account.getUniqueId(); }
        @NotNull @Override public Type getType() { return account.getType(); }
        @NotNull @Override public Status getStatus() { return account.getStatus(); }
        @Nullable @Override public InetAddress getLastAddress() { return account.getLastAddress(); }
        @Nullable @Override public Instant getRegisteredAt() { return account.getRegisteredAt(); }
        @Nullable @Override public Instant getLastLoginAt() { return account.getLastLoginAt(); }
    }
}
