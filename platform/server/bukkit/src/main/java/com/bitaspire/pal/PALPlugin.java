package com.bitaspire.pal;

import com.bitaspire.pal.auth.TwoFactorService;
import com.bitaspire.pal.account.AccountService;
import com.bitaspire.pal.event.PALAccountCreateEvent;
import com.bitaspire.pal.event.PALAccountDeleteEvent;
import com.bitaspire.pal.event.PALSessionCreateEvent;
import com.bitaspire.pal.event.PALSessionInvalidateEvent;
import com.bitaspire.pal.auth.AuthService;
import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.integration.IntegrationManager;
import com.bitaspire.pal.premium.PremiumService;
import com.bitaspire.pal.protocol.ProtocolIdentity;
import com.bitaspire.pal.session.SessionService;
import com.bitaspire.pal.storage.StorageService;
import lombok.AccessLevel;
import lombok.Getter;
import me.croabeast.scheduler.GlobalScheduler;
import me.croabeast.takion.TakionLib;
import org.bstats.bukkit.Metrics;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class PALPlugin extends JavaPlugin implements PALApi, PALHost {

    @Getter
    private Platform platform;
    @Getter
    private GlobalScheduler scheduler;

    private PALLibrary library;
    private BukkitConfiguration configuration;
    private MessageServiceImpl messageService;

    private ConfigurationServiceImpl configurationService;
    private IdentityHookServiceImpl identityHookService;
    private AccountService accountService;
    private AuthService authService;
    private SessionService sessionService;
    private PreAuthServiceImpl preAuthService;
    private TwoFactorService twoFactorService;
    private StorageService storageService;
    private PremiumService premiumService;
    private BridgeService bridgeService;
    @Getter(AccessLevel.PACKAGE)
    private ProtocolServiceImpl protocolService;
    private MigrationServiceImpl migrationService;

    private IntegrationManagerImpl integrationManager;
    private PALCommandManager commandManager;

    @Override
    public void onEnable() {
        Api.api = this;

        platform = PlatformDetector.detect();
        scheduler = GlobalScheduler.getScheduler(this);
        configurationService = new ConfigurationServiceImpl(this);
        configurationService.saveDefaults();
        configurationService.validate();

        configuration = new BukkitConfiguration(this);
        messageService = new MessageServiceImpl(this);
        library = new PALLibrary(this);
        library.reload();

        integrationManager = new IntegrationManagerImpl(this);
        identityHookService = new IdentityHookServiceImpl(this);
        accountService = new AccountService(this, this);
        authService = new AuthService(this, this);
        sessionService = new SessionService(this, this);
        preAuthService = new PreAuthServiceImpl(this);
        twoFactorService = new TwoFactorService(this, this);
        storageService = new StorageService(this, this);
        premiumService = new PremiumService(this, this);
        bridgeService = new BridgeService(this, this);
        protocolService = new ProtocolServiceImpl(this);
        migrationService = new MigrationServiceImpl(this);

        integrationManager.register();
        identityHookService.register();
        if (!storageService.register()) {
            getLogger().severe("PAL storage could not be initialized. Disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        accountService.register();
        authService.register();
        sessionService.register();
        twoFactorService.register();
        preAuthService.register();
        premiumService.register();
        bridgeService.register();
        protocolService.register();
        migrationService.register();

        commandManager = new PALCommandManager(this);
        commandManager.register();

        new Metrics(this, 33120);

        getLogger().info("PAL initialized on " + platform + " with scaffold services.");
        StartupLog.summary(this, this);
    }

    @Override
    public void onDisable() {
        if (commandManager != null) commandManager.unregister();
        if (migrationService != null) migrationService.unregister();
        if (protocolService != null) protocolService.unregister();
        if (bridgeService != null) bridgeService.unregister();
        if (premiumService != null) premiumService.unregister();
        if (preAuthService != null) preAuthService.unregister();
        if (twoFactorService != null) twoFactorService.unregister();
        if (sessionService != null) sessionService.unregister();
        if (authService != null) authService.unregister();
        if (accountService != null) accountService.unregister();
        if (storageService != null) storageService.unregister();
        if (identityHookService != null) identityHookService.unregister();
        if (integrationManager != null) integrationManager.unregister();

        Api.api = null;
    }

    @Override
    public void reload() {
        configurationService.reload();
        configuration = new BukkitConfiguration(this);
        if (messageService != null) messageService.reload();
        library.reload();

        if (integrationManager != null) {
            integrationManager.unregister();
            integrationManager.register();
        }

        if (identityHookService != null) identityHookService.reload();
        if (premiumService != null) premiumService.reload();
        if (storageService != null) storageService.reload();
        if (authService != null) authService.reload();
        if (sessionService != null) sessionService.reload();
        if (twoFactorService != null) twoFactorService.reload();
        if (preAuthService != null) preAuthService.reload();
        if (bridgeService != null) bridgeService.reload();
        if (protocolService != null) protocolService.reload();
        if (migrationService != null) migrationService.reload();

        if (commandManager != null) commandManager.reload();
    }

    @NotNull
    public Plugin getPlugin() {
        return this;
    }

    @NotNull
    public StorageSettings loadStorageSettings() throws java.io.IOException {
        return StorageSettingsLoader.load(this);
    }

    @NotNull
    public AuthOptions loadAuthOptions() {
        return AuthOptionsLoader.load(this);
    }

    @NotNull
    public BridgeOptions loadBridgeOptions() {
        return BridgeOptionsLoader.load(this);
    }

    @NotNull
    public TwoFactorOptions loadTwoFactorOptions() {
        return TwoFactorOptionsLoader.load(this);
    }

    @NotNull
    public java.util.List<com.bitaspire.pal.identity.IdentityResolver> platformIdentityResolvers(
            @NotNull PremiumOptions options) {
        return java.util.Arrays.asList(
                new FloodgateIdentityResolverImpl(this, options),
                new FastLoginIdentityResolverImpl(this, options)
        );
    }

    @Nullable
    @Override
    public ProtocolIdentity consumeVerified(@NotNull String name) {
        return protocolService == null ? null : protocolService.consumeVerified(name);
    }

    @Override
    public void markAuthenticated(@NotNull com.bitaspire.pal.account.PALAccount account) {
        preAuthService.markAuthenticated(account);
    }

    @Override
    public void markUnauthenticated(@NotNull java.util.UUID accountId, @NotNull String name) {
        preAuthService.markUnauthenticated(accountId, name);
    }

    @NotNull
    public java.util.concurrent.CompletionStage<Boolean> beginTwoFactorLogin(
            @NotNull java.util.UUID playerId, @NotNull String playerName,
            @NotNull com.bitaspire.pal.account.PALAccount account,
            @NotNull com.bitaspire.pal.auth.AuthSource source,
            @org.jetbrains.annotations.Nullable java.net.InetAddress address) {
        return twoFactorService.beginLogin(playerId, playerName, account, source, address);
    }

    @NotNull
    public SessionOptions loadSessionOptions() {
        return SessionOptionsLoader.load(this);
    }

    @NotNull
    public PremiumOptions loadPremiumOptions() {
        return PremiumOptionsLoader.load(this);
    }

    @Override
    public void onAccountCreated(@NotNull com.bitaspire.pal.account.PALAccount account) {
        callEvent(new PALAccountCreateEvent(account));
    }

    @Override
    public void onAccountDeleted(@NotNull com.bitaspire.pal.account.PALAccount account) {
        callEvent(new PALAccountDeleteEvent(account));
    }

    @Override
    public void onSessionCreated(@NotNull com.bitaspire.pal.account.PALAccount account,
                                 @NotNull com.bitaspire.pal.session.AuthSession session) {
        callEvent(new PALSessionCreateEvent(account, session));
    }

    @Override
    public void onSessionInvalidated(@NotNull com.bitaspire.pal.session.AuthSession session) {
        callEvent(new PALSessionInvalidateEvent(session));
    }

    @Override
    public void loadDriver(@NotNull com.bitaspire.pal.storage.StorageType type) throws java.sql.SQLException {
        StorageDrivers.resolve(this, type);
    }












    @NotNull
    public TakionLib getLibrary() {
        return library;
    }

    @NotNull
    public Configuration getConfiguration() {
        return configuration;
    }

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

    @NotNull
    public IntegrationManager getIntegrationManager() {
        return integrationManager;
    }

    @NotNull
    PreAuthServiceImpl getPreAuthService() {
        return preAuthService;
    }

    @NotNull
    TwoFactorService getTwoFactorService() {
        return twoFactorService;
    }

    @NotNull
    MessageServiceImpl getMessageService() {
        return messageService;
    }

    @NotNull
    IdentityHookServiceImpl getIdentityHookService() {
        return identityHookService;
    }

    @NotNull
    MigrationServiceImpl getMigrationService() {
        return migrationService;
    }

    void callEvent(@NotNull Event event) {
        scheduler.runTask(() -> getServer().getPluginManager().callEvent(event));
    }
}
