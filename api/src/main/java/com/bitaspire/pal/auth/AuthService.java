package com.bitaspire.pal.auth;

import com.bitaspire.pal.session.SessionService;
import com.bitaspire.pal.account.AccountService;
import com.bitaspire.pal.AbstractService;
import com.bitaspire.pal.AuthOptions;
import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.PALHost;
import com.bitaspire.pal.PremiumOptions;

import com.bitaspire.pal.account.AccountCreateRequest;
import com.bitaspire.pal.account.AccountResult;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.identity.IdentityRequest;
import com.bitaspire.pal.identity.IdentityType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

public class AuthService extends AbstractService {

    @NotNull
    private final PALHost host;

    private final PasswordHasher hasher = new Pbkdf2PasswordHasher();
    private final AuthThrottle throttle = new AuthThrottle();
    private final PendingConfirmations pendingConfirmations = new PendingConfirmations();
    private AuthOptions options;

    public AuthService(@NotNull PALApi api, @NotNull PALHost host) {
        super(api);
        this.host = host;
    }

    @Override
    public boolean register() {
        super.register();
        reload();
        return true;
    }

    public void reload() {
        options = host.loadAuthOptions();
    }

    @NotNull
    public CompletionStage<AuthResult> register(@NotNull AuthRequest request) {
        return logged("registered", "could not register", request, doRegister(request));
    }

    @NotNull
    public CompletionStage<AuthResult> login(@NotNull AuthRequest request) {
        return logged("logged in", "could not log in", request, doLogin(request));
    }

    @NotNull
    public CompletionStage<AuthResult> logout(@NotNull AuthRequest request) {
        return logged("logged out", "could not log out", request, doLogout(request));
    }

    @NotNull
    public CompletionStage<AuthResult> changePassword(@NotNull AuthRequest request) {
        return logged("changed their password", "could not change their password", request, doChangePassword(request));
    }

    /**
     * One console line per attempt. An operator needs to see who got in, who did not and
     * why, and failed logins are the first thing looked at after a compromise.
     */
    @NotNull
    private CompletionStage<AuthResult> logged(
            @NotNull String success,
            @NotNull String failure,
            @NotNull AuthRequest request,
            @NotNull CompletionStage<AuthResult> stage
    ) {
        return stage.thenApply(result -> {
            String who = request.getName() + " (" + address(request) + ")";

            if (result.getType() == AuthResult.Type.SUCCESS)
                host.getLogger().info(who + " " + success + " via " + request.getSource() + ".");
            else if (isRefusal(result.getType()))
                host.getLogger().warning(who + " " + failure + ": " + result.getType() + ".");
            else
                host.getLogger().info(who + " " + failure + ": " + result.getType() + ".");

            return result;
        });
    }

    /** Whether the outcome is worth a warning, and not just the player being told no. */
    private boolean isRefusal(@NotNull AuthResult.Type type) {
        switch (type) {
            case ALREADY_AUTHENTICATED:
            case CONFIRMATION_REQUIRED:
            case NOT_AVAILABLE:
                return false;
            default:
                return true;
        }
    }

    @NotNull
    private String address(@NotNull AuthRequest request) {
        return request.getAddress() == null ? "unknown address" : request.getAddress().getHostAddress();
    }

    @NotNull
    private CompletionStage<AuthResult> doRegister(@NotNull AuthRequest request) {
        if (options == null) reload();
        if (!options.isRegistration()) return completed(AuthResult.Type.NOT_AVAILABLE, "auth.registration-disabled");

        PremiumOptions premium = api.getPremiumService().options();
        if (!premium.isOfflineAccountsEnabled())
            return completed(AuthResult.Type.NOT_AVAILABLE, "auth.offline-disabled");

        String password = request.getSecret();
        AuthResult validation = validateRegistration(request, password);
        if (validation != null) return CompletableFuture.completedFuture(validation);

        return premiumNameCheck(request, premium).thenCompose(refusal -> refusal != null
                ? CompletableFuture.completedFuture(refusal)
                : createOfflineAccount(request, password));
    }

    /**
     * Whether an offline registration has to be refused because the name belongs to a
     * Mojang account, and null when it may go ahead.
     *
     * <p>{@code protect-premium-name-from-offline} is the switch and
     * {@code block-if-premium-name-exists} is what to do about it. {@code ASK} refuses
     * once and remembers, so running the same command again is the confirmation: the
     * player is told the name is somebody's, and gets to insist.
     */
    @NotNull
    private CompletionStage<AuthResult> premiumNameCheck(
            @NotNull AuthRequest request,
            @NotNull PremiumOptions premium
    ) {
        if (!premium.isProtectPremiumNameFromOffline()) return CompletableFuture.completedFuture(null);

        String policy = premium.getPremiumNameConflictPolicy();
        if ("ALLOW".equalsIgnoreCase(policy)) return CompletableFuture.completedFuture(null);

        return api.getPremiumService()
                .resolveIdentity(IdentityRequest.of(request.getName(), request.getAddress()))
                .thenApply(identity -> {
                    // Mojang could not be reached. fallback-on-mojang-error decides whether
                    // that is a reason to stop, and BLOCK means the protection holds.
                    if (identity.getType() == IdentityType.UNKNOWN)
                        return "BLOCK".equalsIgnoreCase(premium.getMojangErrorFallback())
                                ? AuthResult.of(AuthResult.Type.BLOCKED, "auth.premium-name-unverifiable")
                                : null;

                    if (!identity.isPremiumNameExists()) return null;
                    if (!"ASK".equalsIgnoreCase(policy))
                        return AuthResult.of(AuthResult.Type.BLOCKED, "auth.premium-name-protected");

                    return pendingConfirmations.confirm(request.getName())
                            ? null
                            : AuthResult.of(AuthResult.Type.CONFIRMATION_REQUIRED, "auth.premium-name-confirm");
                });
    }

    @NotNull
    private CompletionStage<AuthResult> createOfflineAccount(@NotNull AuthRequest request, @NotNull String password) {
        AccountCreateRequest createRequest = AccountCreateRequest.offline(request.getName(), request.getAddress());

        return accountService().create(createRequest).thenCompose(result -> {
            if (!result.isSuccessful() || result.getAccount() == null) {
                return CompletableFuture.completedFuture(mapAccountResult(result));
            }

            PasswordHash hash = hasher.hash(password.toCharArray());
            clear(password);

            return storage().savePasswordHash(result.getAccount().getUniqueId(), hash)
                    .thenCompose(ignored -> storage().audit(result.getAccount().getUniqueId(), result.getAccount().getName(),
                            "auth.register", request.getAddress(), result.getAccount().getType().name()))
                    .thenCompose(ignored -> startSession(result.getAccount(), request))
                    .thenApply(ignored -> AuthResult.of(AuthResult.Type.SUCCESS, "auth.registered"));
        }).exceptionally(throwable -> AuthResult.of(AuthResult.Type.ERROR, "auth.error"));
    }

    @NotNull
    private CompletionStage<AuthResult> doLogin(@NotNull AuthRequest request) {
        if (options == null) reload();

        AuthResult.Type throttleResult = throttle.check(request.getName(), request.getAddress(), options);
        if (throttleResult != null) return completed(throttleResult, throttleResult == AuthResult.Type.BLOCKED ? "security.locked" : "auth.rate-limited");

        String password = request.getSecret();
        if (isBlank(password)) return failedAttempt(request, AuthResult.Type.INVALID_SECRET, "auth.invalid-password");

        return accountService().findByName(request.getName()).thenCompose(account -> {
            if (!account.isPresent()) {
                return failedAttempt(request, AuthResult.Type.NOT_REGISTERED, "auth.not-registered");
            }

            PALAccount palAccount = account.get();
            if (sessionService().isAuthenticated(palAccount.getUniqueId(), palAccount.getName(), request.getAddress())) {
                return completed(AuthResult.Type.ALREADY_AUTHENTICATED, "auth.already-logged");
            }

            return storage().findPasswordHash(palAccount.getUniqueId()).thenCompose(hash -> {
                if (!hash.isPresent() || !hasher.verify(password.toCharArray(), hash.get())) {
                    clear(password);
                    return failedAttempt(request, AuthResult.Type.INVALID_SECRET, "auth.invalid-password");
                }

                clear(password);
                throttle.success(request.getName(), request.getAddress());

                CompletionStage<Void> rehashStage = options.isRehash() && hasher.needsRehash(hash.get())
                        ? storage().savePasswordHash(palAccount.getUniqueId(), hasher.hash(request.getSecret().toCharArray()))
                        : CompletableFuture.completedFuture(null);

                return rehashStage
                        .thenCompose(ignored -> storage().loginAttempt(palAccount.getUniqueId(), request.getName(), request.getAddress(), true, null))
                        .thenCompose(ignored -> storage().audit(palAccount.getUniqueId(), palAccount.getName(), "auth.login",
                                request.getAddress(), request.getSource().name()))
                        .thenCompose(ignored -> host.beginTwoFactorLogin(
                                request.getUniqueId(),
                                request.getName(),
                                palAccount,
                                request.getSource(),
                                request.getAddress()
                        ))
                        .thenCompose(required -> required
                                ? completed(AuthResult.Type.BLOCKED, "security.two-factor-required")
                                : startSession(palAccount, request).thenApply(ignored -> AuthResult.success()));
            });
        }).exceptionally(throwable -> AuthResult.of(AuthResult.Type.ERROR, "auth.error"));
    }

    @NotNull
    private CompletionStage<AuthResult> doLogout(@NotNull AuthRequest request) {
        return accountService().findByName(request.getName()).thenCompose(account -> {
            UUID uniqueId = account.map(PALAccount::getUniqueId).orElse(request.getUniqueId());
            String name = account.map(PALAccount::getName).orElse(request.getName());

            if (!sessionService().isAuthenticated(uniqueId, name, request.getAddress())) {
                return completed(AuthResult.Type.NOT_AVAILABLE, "auth.not-logged");
            }

            return sessionService().invalidateAsync(uniqueId)
                    .thenRun(() -> host.markUnauthenticated(uniqueId, name))
                    .thenCompose(ignored -> storage().audit(uniqueId, name, "auth.logout", request.getAddress(), request.getSource().name()))
                    .thenApply(ignored -> AuthResult.of(AuthResult.Type.SUCCESS, "auth.logout"));
        }).exceptionally(throwable -> AuthResult.of(AuthResult.Type.ERROR, "auth.error"));
    }

    @NotNull
    private CompletionStage<AuthResult> doChangePassword(@NotNull AuthRequest request) {
        if (options == null) reload();

        String current = request.getSecret();
        String next = request.getNewSecret();
        if (isBlank(current) || isBlank(next)) return completed(AuthResult.Type.INVALID_SECRET, "auth.invalid-password");

        AuthResult validation = validatePassword(request.getName(), next);
        if (validation != null) return CompletableFuture.completedFuture(validation);

        return accountService().findByName(request.getName()).thenCompose(account -> {
            if (!account.isPresent()) return completed(AuthResult.Type.NOT_REGISTERED, "auth.not-registered");

            PALAccount palAccount = account.get();

            return storage().findPasswordHash(palAccount.getUniqueId()).thenCompose(hash -> {
                if (!hash.isPresent() || !hasher.verify(current.toCharArray(), hash.get())) {
                    clear(current);
                    clear(next);
                    return completed(AuthResult.Type.INVALID_SECRET, "auth.invalid-password");
                }

                clear(current);
                PasswordHash nextHash = hasher.hash(next.toCharArray());
                clear(next);

                CompletionStage<Void> invalidation = options.isChangeInvalidates()
                        ? sessionService().invalidateAsync(palAccount.getUniqueId())
                        .thenRun(() -> host.markUnauthenticated(palAccount.getUniqueId(), palAccount.getName()))
                        : CompletableFuture.completedFuture(null);

                return invalidation
                        .thenCompose(ignored -> storage().savePasswordHash(palAccount.getUniqueId(), nextHash))
                        .thenCompose(ignored -> storage().audit(palAccount.getUniqueId(), palAccount.getName(),
                                "auth.password", request.getAddress(), request.getSource().name()))
                        .thenApply(ignored -> AuthResult.of(AuthResult.Type.SUCCESS, "auth.password-changed"));
            });
        }).exceptionally(throwable -> AuthResult.of(AuthResult.Type.ERROR, "auth.error"));
    }

    private AuthResult validateRegistration(@NotNull AuthRequest request, @Nullable String password) {
        if (!options.getNamePattern().matcher(request.getName()).matches())
            return AuthResult.of(AuthResult.Type.INVALID_SECRET, "auth.invalid-name");

        AuthResult passwordResult = validatePassword(request.getName(), password);
        if (passwordResult != null) return passwordResult;

        if (options.isRepeat() && !password.equals(request.getConfirmation()))
            return AuthResult.of(AuthResult.Type.INVALID_CONFIRMATION, "auth.password-mismatch");

        return null;
    }

    private AuthResult validatePassword(@NotNull String name, @Nullable String password) {
        if (isBlank(password)) return AuthResult.of(AuthResult.Type.INVALID_SECRET, "auth.invalid-password");
        if (password.length() < options.getMinLength()) return AuthResult.of(AuthResult.Type.PASSWORD_WEAK, "auth.password-short");
        if (password.length() > options.getMaxLength()) return AuthResult.of(AuthResult.Type.PASSWORD_WEAK, "auth.password-long");
        if (options.isBlockUsername() && password.toLowerCase().contains(name.toLowerCase())) {
            return AuthResult.of(AuthResult.Type.PASSWORD_WEAK, "auth.password-name");
        }
        if (options.isCommon(password)) return AuthResult.of(AuthResult.Type.PASSWORD_WEAK, "auth.password-common");

        return null;
    }

    @Nullable
    public AuthResult validateNewPassword(@NotNull String name, @Nullable String password, @Nullable String confirmation) {
        if (options == null) reload();

        AuthResult result = validatePassword(name, password);
        if (result != null) return result;

        return !password.equals(confirmation)
                ? AuthResult.of(AuthResult.Type.INVALID_CONFIRMATION, "auth.password-mismatch")
                : null;
    }

    @NotNull
    public PasswordHash hashPassword(@NotNull String password) {
        return hasher.hash(password.toCharArray());
    }

    /**
     * Registers the account for a connection that was already proved: the vanilla
     * encryption handshake on a modded server, online-mode or FastLogin on Bukkit, or a
     * verified session the proxy published. Nobody typed a password, so PAL writes one.
     *
     * <p>Every platform that owns accounts goes through here, which is what keeps the
     * behaviour identical between Bukkit and the mod loaders. The proxy has no account
     * layer and never calls it.
     *
     * <p>A password is generated even when it is never shown: an account whose only way in
     * is premium verification cannot be recovered when Mojang is unreachable, and an
     * admin-issued reset needs something to replace.
     */
    @NotNull
    public CompletionStage<VerifiedRegistration> registerVerified(
            @NotNull AccountCreateRequest request,
            @NotNull PremiumOptions premium
    ) {
        if (options == null) reload();
        if (!premium.isAutoRegister()) return CompletableFuture.completedFuture(VerifiedRegistration.failed());

        return accountService().create(request).thenCompose(result -> {
            PALAccount account = result.getAccount();
            if (!result.isSuccessful() || account == null) {
                return CompletableFuture.completedFuture(VerifiedRegistration.failed());
            }

            if (!premium.isAutoRegisterPassword()) {
                return CompletableFuture.completedFuture(VerifiedRegistration.of(account, null));
            }

            String password = PasswordGenerator.generate(
                    premium.getAutoRegisterPasswordLength(),
                    options.getMinLength(),
                    options.getMaxLength());

            return storage().savePasswordHash(account.getUniqueId(), hasher.hash(password.toCharArray()))
                    .thenCompose(ignored -> storage().audit(account.getUniqueId(), account.getName(),
                            "auth.auto-register", request.getAddress(), account.getType().name()))
                    .thenApply(ignored -> VerifiedRegistration.of(
                            account, premium.isAutoRegisterShowPassword() ? password : null));
        }).exceptionally(throwable -> VerifiedRegistration.failed());
    }

    private CompletionStage<Void> startSession(@NotNull PALAccount account, @NotNull AuthRequest request) {
        return sessionService().create(account, request.getSource(), request.getAddress()).thenApply(session -> {
            host.markAuthenticated(account);
            return null;
        });
    }

    private CompletionStage<AuthResult> failedAttempt(@NotNull AuthRequest request, @NotNull AuthResult.Type type, @NotNull String messageKey) {
        throttle.failure(request.getName(), request.getAddress(), options);

        return storage().loginAttempt(request.getUniqueId(), request.getName(), request.getAddress(), false, messageKey)
                .thenApply(ignored -> AuthResult.of(type, messageKey));
    }

    private AuthResult mapAccountResult(@NotNull AccountResult result) {
        switch (result.getType()) {
            case ALREADY_EXISTS:
                return AuthResult.of(AuthResult.Type.ALREADY_REGISTERED, "auth.already-registered");
            case NAME_LOCKED:
                return AuthResult.of(AuthResult.Type.BLOCKED, "account.name-locked");
            case INVALID_REQUEST:
                return AuthResult.of(AuthResult.Type.INVALID_SECRET, result.getMessageKey());
            default:
                return AuthResult.of(AuthResult.Type.ERROR, result.getMessageKey());
        }
    }

    private CompletionStage<AuthResult> completed(@NotNull AuthResult.Type type, @NotNull String messageKey) {
        return CompletableFuture.completedFuture(AuthResult.of(type, messageKey));
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private void clear(String value) {
        if (value == null) return;

        char[] chars = value.toCharArray();
        Arrays.fill(chars, '\0');
    }

    private AccountService accountService() {
        return (AccountService) api.getAccountService();
    }

    /**
     * Names that were told once that they belong to somebody on Mojang. Running the same
     * command again inside the window is what counts as the answer.
     */
    private static final class PendingConfirmations {

        private static final long TTL_MILLIS = 300_000L;

        private final java.util.Map<String, Long> asked = new java.util.concurrent.ConcurrentHashMap<>();

        /** True when this name was already asked and is answering now. */
        boolean confirm(@NotNull String name) {
            String key = name.toLowerCase(java.util.Locale.ROOT);
            long now = System.currentTimeMillis();

            asked.values().removeIf(askedAt -> now - askedAt > TTL_MILLIS);

            Long askedAt = asked.remove(key);
            if (askedAt != null && now - askedAt <= TTL_MILLIS) return true;

            asked.put(key, now);
            return false;
        }
    }

    private SessionService sessionService() {
        return (SessionService) api.getSessionService();
    }
}
