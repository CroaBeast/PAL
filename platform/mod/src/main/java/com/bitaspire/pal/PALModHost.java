package com.bitaspire.pal;

import com.bitaspire.pal.auth.Pbkdf2PasswordHasher;
import com.bitaspire.pal.auth.TwoFactorService;
import com.bitaspire.pal.account.AccountService;
import com.bitaspire.pal.auth.AuthService;
import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.mod.Messages;
import com.bitaspire.pal.mod.ModReply;
import com.bitaspire.pal.mod.auth.ModPlayers;
import com.bitaspire.pal.mod.auth.PreAuthGuard;
import com.bitaspire.pal.mod.auth.PremiumFlow;
import com.bitaspire.pal.mod.login.PremiumLogin;
import com.bitaspire.pal.mod.login.PremiumNameCache;
import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.mod.net.ProxyMessages;
import com.bitaspire.pal.integration.Integration;
import com.bitaspire.pal.integration.IntegrationManager;
import com.bitaspire.pal.premium.PremiumService;
import com.bitaspire.pal.session.SessionService;
import com.bitaspire.pal.storage.StorageService;
import com.bitaspire.pal.storage.StorageType;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * PAL implementation for modded servers.
 * <p>
 * It lives in {@code com.bitaspire.pal} on purpose: that is where {@link PALHost} and the
 * option types it hands back are declared.
 */
public final class PALModHost implements PALApi, PALHost {

    private static final Logger LOGGER = Logger.getLogger("PAL");

    @Getter
    private final File dataFolder;

    // Every loader shares this class, so the platform cannot be a constant here.
    @Getter
    @NotNull
    private final Platform platform;

    // name_key of premium accounts. The mixin reads this from the netty thread,
    // so it has to be an in-memory lookup.
    private final Set<String> premiumNames = ConcurrentHashMap.newKeySet();

    /** Only built for {@code premium.detect.mode=LOOKUP}; null in every other mode. */
    private volatile PremiumNameCache premiumNameCache;

    private StorageService storageService;
    private AccountService accountService;
    private AuthService authService;
    private SessionService sessionService;
    private PremiumService premiumService;
    private BridgeService bridgeService;
    private TwoFactorService twoFactorService;

    @Getter
    private final IntegrationManager integrationManager = new NoIntegrations();

    private ModConfig config = null;

    /** Set by the loader before start(), so the announcement can carry it. */
    @Setter
    private String modVersion = "unknown";

    @Getter
    private final ProxyMessages proxyMessages;

    /**
     * What an unauthenticated player may do. Built here rather than by each loader so the
     * four of them share one state machine.
     */
    @Getter
    private final PreAuthGuard guard;

    @Getter
    private Messages messages;

    public PALModHost(@NotNull File dataFolder, @NotNull Platform platform) {
        this.dataFolder = dataFolder;
        this.platform = platform;
        this.proxyMessages = new ProxyMessages(
                platform,
                () -> modVersion,
                () -> config().bridge().getSecret(),
                () -> config().roleSkewSeconds());

        this.messages = Messages.load(dataFolder, LOGGER);
        this.guard = new PreAuthGuard(
                this, proxyMessages, config().preAuth(), messages,
                new PremiumFlow(this, () -> config().premium(), this::loginGateEnabled,
                        this::markPremium, this::unmarkPremium, LOGGER),
                PremiumLogin::wasVerified,
                this::blocksDirectBackend, LOGGER);

        // A realm only matters once something applies it.
        proxyMessages.setRealmListener(guard::realm);
    }

    /**
     * Hands the guard the loader's own player handling, and tells it whether the server
     * itself runs online-mode. Called once, before any player can join.
     */
    public void bindPlayers(@NotNull ModPlayers players, @NotNull java.util.function.BooleanSupplier onlineMode) {
        guard.bind(players, onlineMode);
    }

    @NotNull
    private ModConfig config() {
        if (config == null) config = ModConfig.load(dataFolder, LOGGER);
        return config;
    }

    @NotNull
    @Override
    public Configuration getConfiguration() {
        return config().configuration();
    }

    /** Starts routing proxy messages over the loader's channels. */
    public void bindTransport(@NotNull MessageTransport transport) {
        proxyMessages.bind(transport);
    }

    public boolean start() {
        Api.api = this;
        config = ModConfig.load(dataFolder, LOGGER);

        storageService = new StorageService(this, this);
        accountService = new AccountService(this, this);
        authService = new AuthService(this, this);
        sessionService = new SessionService(this, this);
        premiumService = new PremiumService(this, this);
        bridgeService = new BridgeService(this, this);
        twoFactorService = new TwoFactorService(this, this);

        if (!storageService.register()) {
            LOGGER.severe("PAL storage could not be initialized.");
            return false;
        }

        accountService.register();
        authService.register();
        sessionService.register();
        twoFactorService.register();
        premiumService.register();
        bridgeService.register();

        refreshPremiumNames();
        configurePremiumLoginGate();

        LOGGER.info("PAL initialized on " + platform + ".");
        StartupLog.summary(this, this);
        return true;
    }

    public void stop() {
        PremiumLogin.gate(name -> false);
        guard.shutdown();
        proxyMessages.unbind();

        if (bridgeService != null) bridgeService.unregister();
        if (premiumService != null) premiumService.unregister();
        if (twoFactorService != null) twoFactorService.unregister();
        if (sessionService != null) sessionService.unregister();
        if (authService != null) authService.unregister();
        if (accountService != null) accountService.unregister();
        if (storageService != null) storageService.unregister();

        Api.api = null;
    }

    /** Reloads the premium name cache from the database. */
    public void refreshPremiumNames() {
        storageService.findPremiumNameKeys().whenComplete((keys, error) -> {
            if (error != null) {
                LOGGER.warning("Could not load premium names: " + error.getMessage());
                return;
            }
            premiumNames.clear();
            premiumNames.addAll(keys);
            LOGGER.info("PAL loaded " + keys.size() + " premium account(s).");
        });
    }

    /** Marks a name as premium in the cache, without waiting for a database reload. */
    public void markPremium(@NotNull String name) {
        premiumNames.add(name.toLowerCase(Locale.ROOT));
    }

    public void unmarkPremium(@NotNull String name) {
        premiumNames.remove(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether the login gate asked Mojang about this name. A player who is online under a
     * name this returns true for was verified by vanilla's own handshake.
     */
    public boolean isPremiumName(@NotNull String name) {
        return premiumNames.contains(name.toLowerCase(Locale.ROOT));
    }

    // ---------- PALHost ----------

    @NotNull
    public Logger getLogger() {
        return LOGGER;
    }


    @NotNull
    public StorageSettings loadStorageSettings() {
        return config().storage(dataFolder);
    }

    @NotNull
    public AuthOptions loadAuthOptions() {
        return config().auth();
    }

    @NotNull
    public BridgeOptions loadBridgeOptions() {
        return config().bridge();
    }

    @NotNull
    public TwoFactorOptions loadTwoFactorOptions() {
        return config().twoFactor();
    }

    @NotNull
    public SessionOptions loadSessionOptions() {
        return config().session();
    }

    @NotNull
    public PremiumOptions loadPremiumOptions() {
        return config().premium();
    }

    @NotNull
    public com.bitaspire.pal.mod.forwarding.ForwardingOptions loadForwardingOptions() {
        return config().forwarding();
    }

    /**
     * Whether a connection from this address has to be refused because it did not come
     * through the proxy. Off until {@code bridge.backend-guard} is on, and before the
     * bridge service exists there is nothing to ask.
     */
    private boolean blocksDirectBackend(@NotNull java.net.InetAddress address) {
        return bridgeService != null && bridgeService.blocksDirectBackend(address);
    }

    /** Whether the login mixin may ask anyone for encryption. Nothing can be verified without it. */
    private boolean loginGateEnabled() {
        PremiumOptions premium = config().premium();
        return premium.isEnabled()
                && premium.getMode() != IdentityMode.OFFLINE_ONLY
                && config().protocol().isEnabled();
    }

    private void configurePremiumLoginGate() {
        if (!loginGateEnabled()) {
            PremiumLogin.gate(name -> false);
            premiumNameCache = null;
            return;
        }

        PremiumOptions premium = config().premium();
        PremiumOptions.DetectMode mode = premium.getDetectMode().resolve(premium.getMode());

        if (mode == PremiumOptions.DetectMode.ALL) {
            // Nothing to look up and nothing to remember: every connection is asked, and
            // the ones that cannot answer were never going to be offline accounts here.
            premiumNameCache = null;
            PremiumLogin.gate(name -> true);
            return;
        }

        if (mode == PremiumOptions.DetectMode.LOOKUP) {
            PremiumNameCache cache = new PremiumNameCache(
                    this, premium.getNativeCacheMinutes(), premium.getDetectLookupWaitMillis());
            premiumNameCache = cache;

            // Stored names first: that answer costs nothing and is already reason enough to
            // challenge. The cache is only consulted for names PAL has never marked.
            PremiumLogin.gate(name -> premiumNames.contains(name.toLowerCase(Locale.ROOT))
                    || cache.isPremium(name));
            return;
        }

        premiumNameCache = null;
        PremiumLogin.gate(name -> premiumNames.contains(name.toLowerCase(Locale.ROOT)));
    }

    /**
     * The core reaches these when something other than a command authenticates an
     * account: a session the proxy published through the bridge, an admin force-logout,
     * an expiry. On Bukkit they are events; here they move the pre-auth guard.
     */
    @Override
    public void markAuthenticated(@NotNull com.bitaspire.pal.account.PALAccount account) {
        guard.markedAuthenticated(account.getUniqueId(), account.getName());
    }

    @Override
    public void markUnauthenticated(@NotNull java.util.UUID accountId, @NotNull String name) {
        guard.markedUnauthenticated(accountId, name);
    }

    @Override
    public void loadDriver(@NotNull StorageType type) throws SQLException {
        // The driver ships inside the jar, so forcing its registration is enough.
        // Only SQLite ships in the mod jar. Anything else has to be on the server
        // classpath already, so it is looked up rather than assumed missing.
        String driver = driverClass(type);

        try {
            Class.forName(driver);
        } catch (ClassNotFoundException exception) {
            throw new SQLException("PAL on " + platform + " ships only the SQLite driver. "
                    + "storage.type=" + type + " needs " + driver + " on the server classpath.", exception);
        }
    }

    @NotNull
    private static String driverClass(@NotNull StorageType type) throws SQLException {
        switch (type) {
            case SQLITE: return "org.sqlite.JDBC";
            case MYSQL: return "com.mysql.cj.jdbc.Driver";
            case MARIADB: return "org.mariadb.jdbc.Driver";
            case POSTGRESQL: return "org.postgresql.Driver";
            default: throw new SQLException("PAL cannot pick a driver for storage.type=" + type);
        }
    }

    // ---------- PALApi ----------











    @NotNull
    public AccountService getAccountService() {
        return accountService;
    }

    @NotNull
    public AuthService getAuthService() {
        return authService;
    }

    @NotNull
    public SessionService getSessionService() {
        return sessionService;
    }

    @NotNull
    public StorageService getStorageService() {
        return storageService;
    }

    @NotNull
    public PremiumService getPremiumService() {
        return premiumService;
    }

    @NotNull
    public BridgeService getBridgeService() {
        return bridgeService;
    }

    @Override
    public void reload() {
        config = ModConfig.load(dataFolder, LOGGER);
        messages = Messages.load(dataFolder, LOGGER);
        guard.reload(config.preAuth(), messages);

        if (premiumService != null) premiumService.reload();
        if (storageService != null) storageService.reload();
        if (authService != null) authService.reload();
        if (sessionService != null) sessionService.reload();
        if (twoFactorService != null) twoFactorService.reload();
        if (bridgeService != null) bridgeService.reload();
        refreshPremiumNames();
        configurePremiumLoginGate();
    }

    // ---------- two-factor ----------
    //
    // The service speaks in PlayerRef, which is PAL's own type rather than a loader's, so
    // the translation into something a command package can hold happens here rather than
    // in each loader.

    public boolean hasPendingTwoFactor(@NotNull java.util.UUID playerId) {
        return twoFactorService != null && twoFactorService.hasPending(playerId);
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> twoFactorSetup(
            @NotNull java.util.UUID playerId, @NotNull String name, @Nullable java.net.InetAddress address) {
        return twoFactor(service -> service.startSetup(new PlayerRef(playerId, name, address)));
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> twoFactorConfirm(
            @NotNull java.util.UUID playerId, @NotNull String name, @Nullable java.net.InetAddress address,
            @NotNull String code) {
        return twoFactor(service -> service.confirmSetup(new PlayerRef(playerId, name, address), code));
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> twoFactorDisable(
            @NotNull java.util.UUID playerId, @NotNull String name, @Nullable java.net.InetAddress address,
            @NotNull String code) {
        return twoFactor(service -> service.disable(new PlayerRef(playerId, name, address), code));
    }

    /** The code that answers a login challenge. {@code recovery} spends a backup code instead. */
    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> twoFactorVerify(
            @NotNull java.util.UUID playerId, @NotNull String name, @Nullable java.net.InetAddress address,
            @NotNull String code, boolean recovery) {
        return twoFactor(service -> service.verifyPending(new PlayerRef(playerId, name, address), code, recovery))
                .thenApply(reply -> {
                    // A passed challenge is what finally creates the session, so the guard
                    // has to hear about it the same way a /login would tell it.
                    if (!hasPendingTwoFactor(playerId) && sessionService.isAuthenticated(playerId))
                        guard.authenticated(playerId);
                    return reply;
                });
    }

    @NotNull
    private java.util.concurrent.CompletionStage<ModReply> twoFactor(
            @NotNull java.util.function.Function<TwoFactorService,
                    java.util.concurrent.CompletionStage<TwoFactorService.TwoFactorResult>> action) {
        if (twoFactorService == null)
            return java.util.concurrent.CompletableFuture.completedFuture(ModReply.of("auth.not-available"));

        return action.apply(twoFactorService).thenApply(PALModHost::toReply);
    }

    @NotNull
    private static ModReply toReply(@NotNull TwoFactorService.TwoFactorResult result) {
        java.util.List<Object> placeholders = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Object> entry : result.getPlaceholders().entrySet()) {
            placeholders.add(entry.getKey());
            placeholders.add(entry.getValue());
        }

        ModReply reply = ModReply.of(result.getMessageKey(), placeholders.toArray());
        // Backup codes are shown once, at the moment they are created, and never again.
        if (!result.getBackupCodes().isEmpty())
            reply.and("security.two-factor-backup-codes", "codes", String.join(", ", result.getBackupCodes()));

        return reply;
    }

    // ---------- admin ----------
    //
    // The Bukkit half of these lives in PALAdminSubCommand. Same core calls, same audit
    // entries; what a loader adds is the command tree and who is allowed to run it.

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> adminAccount(@NotNull String name) {
        return accountService.findByName(name).thenApply(account -> {
            if (!account.isPresent()) return ModReply.of("account.not-found", "player", name);

            com.bitaspire.pal.account.PALAccount found = account.get();
            return ModReply.of("admin.account-header", "player", found.getName())
                    .and("admin.account-uuid", "uuid", found.getUniqueId())
                    .and("admin.account-type", "type", found.getType(), "status", found.getStatus())
                    .and("admin.account-registered", "registered", text(found.getRegisteredAt()))
                    .and("admin.account-last-login", "last_login", text(found.getLastLoginAt()));
        });
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> adminForceLogin(
            @NotNull String name, @Nullable java.net.InetAddress address, @NotNull String by) {
        return withAccount(name, account -> sessionService
                .create(account, com.bitaspire.pal.auth.AuthSource.ADMIN, address)
                .thenRun(() -> markAuthenticated(account))
                .thenCompose(ignored -> storageService.audit(
                        account.getUniqueId(), account.getName(), "auth.admin-force-login", address, by))
                .thenApply(ignored -> ModReply.of("admin.force-login", "player", account.getName())));
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> adminForceLogout(@NotNull String name, @NotNull String by) {
        return withAccount(name, account -> sessionService.invalidateAsync(account.getUniqueId())
                .thenRun(() -> markUnauthenticated(account.getUniqueId(), account.getName()))
                .thenCompose(ignored -> storageService.audit(
                        account.getUniqueId(), account.getName(), "auth.admin-force-logout", null, by))
                .thenApply(ignored -> ModReply.of("admin.force-logout", "player", account.getName())));
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> adminResetPassword(
            @NotNull String name, @NotNull String password, @NotNull String by) {
        if (password.trim().isEmpty())
            return java.util.concurrent.CompletableFuture.completedFuture(ModReply.of("admin.reset-password-empty"));

        return withAccount(name, account -> storageService
                .savePasswordHash(account.getUniqueId(), new Pbkdf2PasswordHasher().hash(password.toCharArray()))
                .thenCompose(ignored -> sessionService.invalidateAsync(account.getUniqueId()))
                .thenRun(() -> markUnauthenticated(account.getUniqueId(), account.getName()))
                .thenCompose(ignored -> storageService.audit(
                        account.getUniqueId(), account.getName(), "auth.admin-reset-password", null, by))
                .thenApply(ignored -> ModReply.of("admin.reset-password", "player", account.getName())));
    }

    @NotNull
    public java.util.concurrent.CompletionStage<ModReply> adminUnregister(@NotNull String name, @NotNull String by) {
        return withAccount(name, account -> sessionService.invalidateAsync(account.getUniqueId())
                .thenRun(() -> markUnauthenticated(account.getUniqueId(), account.getName()))
                .thenCompose(ignored -> accountService.delete(account.getUniqueId()))
                .thenCompose(ignored -> storageService.audit(
                        account.getUniqueId(), account.getName(), "account.admin-unregister", null, by))
                .thenApply(ignored -> {
                    unmarkPremium(account.getName());
                    return ModReply.of("admin.unregister", "player", account.getName());
                }));
    }

    @NotNull
    private java.util.concurrent.CompletionStage<ModReply> withAccount(
            @NotNull String name,
            @NotNull java.util.function.Function<com.bitaspire.pal.account.PALAccount,
                    java.util.concurrent.CompletionStage<ModReply>> action) {
        return accountService.findByName(name).thenCompose(account -> account.isPresent()
                ? action.apply(account.get())
                : java.util.concurrent.CompletableFuture.completedFuture(
                        ModReply.of("account.not-found", "player", name)));
    }

    @NotNull
    private static String text(@Nullable Object value) {
        return value == null ? "never" : String.valueOf(value);
    }

    /** Marks the account as PREMIUM and updates the cache. */
    @NotNull
    public java.util.concurrent.CompletionStage<Boolean> markAccountPremium(
            @NotNull com.bitaspire.pal.account.PALAccount account) {
        StoredAccount updated = new StoredAccount(
                account.getUniqueId(), account.getName(),
                com.bitaspire.pal.account.PALAccount.Type.PREMIUM, account.getStatus(),
                account.getLastAddress(), account.getRegisteredAt(), account.getLastLoginAt());

        return accountService.update(updated).thenApply(result -> {
            markPremium(account.getName());
            return true;
        });
    }

    /** FastLogin, Floodgate, LuckPerms and PlaceholderAPI do not exist on modded servers. */
    private static final class NoIntegrations implements IntegrationManager {

        @NotNull @Override
        public Collection<Integration> getIntegrations() { return Collections.emptyList(); }

        @NotNull @Override
        public Optional<Integration> getIntegration(@NotNull Integration.Type integration) {
            return Optional.empty();
        }

        @Override
        public boolean isEnabled(@NotNull Integration.Type integration) { return false; }
    }
}
