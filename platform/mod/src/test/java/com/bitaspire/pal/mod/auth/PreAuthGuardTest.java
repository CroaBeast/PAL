package com.bitaspire.pal.mod.auth;

import com.bitaspire.pal.Configuration;
import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.TestOptions;
import com.bitaspire.pal.PremiumOptions;
import com.bitaspire.pal.account.AccountCreateRequest;
import com.bitaspire.pal.account.AccountNameLock;
import com.bitaspire.pal.account.AccountResult;
import com.bitaspire.pal.account.AccountService;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.auth.AuthService;
import com.bitaspire.pal.auth.VerifiedRegistration;
import com.bitaspire.pal.auth.AuthSource;
import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.identity.IdentityProvider;
import com.bitaspire.pal.identity.IdentityRequest;
import com.bitaspire.pal.identity.IdentityResult;
import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.integration.IntegrationManager;
import com.bitaspire.pal.mod.Messages;
import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.mod.net.ProxyMessages;
import com.bitaspire.pal.premium.LookupResult;
import com.bitaspire.pal.premium.PremiumService;
import com.bitaspire.pal.session.AuthSession;
import com.bitaspire.pal.session.SessionService;
import com.bitaspire.pal.storage.StorageService;
import com.bitaspire.pal.wire.Realm;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Loader-free, which is the point: Forge, NeoForge, Fabric and Sponge all run this code. */
class PreAuthGuardTest {

    /** Non-null placeholder for fakes that override every method they are asked for. */
    private static final PALApi NO_API = (PALApi) java.lang.reflect.Proxy.newProxyInstance(
            PALApi.class.getClassLoader(),
            new Class<?>[]{PALApi.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException(method.getName()); });

    private static final String SECRET = "a-real-secret";

    private final RecordingPlayers players = new RecordingPlayers();
    private final FakeSessions sessions = new FakeSessions();
    private final ProxyMessages proxy = new ProxyMessages(
            Platform.FABRIC, () -> "test", () -> SECRET, () -> 30);

    private final FakeApi api = new FakeApi(sessions);
    private boolean directBackendBlocked = false;

    private PreAuthGuard guard() {
        // Premium off: these cases are about the state machine, and PremiumFlowTest
        // covers the auto-login decisions on their own.
        PremiumFlow premium = new PremiumFlow(
                api, TestOptions::disabled, () -> false,
                name -> {}, name -> {}, Logger.getLogger("PAL-test"));

        PreAuthGuard guard = new PreAuthGuard(
                api, proxy, PreAuthOptions.defaults(), Messages.defaults(), premium,
                name -> false, address -> directBackendBlocked, Logger.getLogger("PAL-test"));

        guard.bind(players, () -> false);
        proxy.setRealmListener(guard::realm);
        return guard;
    }

    @Test
    void refusesEverythingUntilTheySignIn() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        assertTrue(guard.blocks(player, Restriction.MOVEMENT));
        assertTrue(guard.blocks(player, Restriction.BLOCK_BREAK));
        assertTrue(guard.blocks(player, Restriction.CHAT));
        assertTrue(guard.blocksCommand(player, "/home"));
    }

    /** Without this, nobody could ever log in. */
    @Test
    void letsTheLoginCommandThrough() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        assertFalse(guard.blocksCommand(player, "/login hunter2"));
        assertFalse(guard.blocksCommand(player, "/minecraft:register a b"));
    }

    @Test
    void hasNoOpinionOnSomeoneItNeverSawJoin() {
        assertFalse(guard().blocks(UUID.randomUUID(), Restriction.MOVEMENT));
    }

    @Test
    void liftsTheRestrictionsOnceAuthenticated() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        sessions.authenticated = true;
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));
        assertFalse(guard.blocks(player, Restriction.CHAT));
    }

    /**
     * A force-logout, a password reset or an expiry reaches the guard through the core,
     * which is what puts the player back into the auth realm.
     */
    @Test
    void putsThemBackWhenTheSessionIsTakenAway() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        sessions.authenticated = true;
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));

        sessions.authenticated = false;
        guard.markedUnauthenticated(UUID.randomUUID(), "Steve");
        assertTrue(guard.blocks(player, Restriction.MOVEMENT));
    }

    /** The same path a bridge session from the proxy takes: by name, not by command. */
    @Test
    void acceptsAnAuthenticationFromTheCore() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        sessions.authenticated = true;
        guard.markedAuthenticated(UUID.randomUUID(), "Steve");

        assertEquals(Realm.LOBBY, guard.realmOf(player));
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));
    }

    /** A lobby realm is where an authenticated player belongs, so it takes nothing away. */
    @Test
    void appliesTheRealmTheProxyGranted() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        assertEquals(Realm.AUTH, guard.realmOf(player));
        assertTrue(guard.blocks(player, Restriction.MOVEMENT));

        proxy.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.LOBBY, "lobby", null, false, SECRET));

        assertEquals(Realm.LOBBY, guard.realmOf(player));
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));
    }

    /** Limbo holds them still but lets them talk, which is the point of a holding server. */
    @Test
    void limboKeepsChatAndCommands() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        proxy.accept(player, RealmMessage.CHANNEL,
                RealmMessage.encode(player, Realm.LIMBO, "limbo", null, false, SECRET));

        assertTrue(guard.blocks(player, Restriction.MOVEMENT));
        assertFalse(guard.blocks(player, Restriction.CHAT));
        assertFalse(guard.blocksCommand(player, "/list"));
    }

    @Test
    void tellsTheProxyWhenTheyAuthenticate() {
        RecordingTransport transport = new RecordingTransport();
        proxy.bind(transport);

        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");
        guard.authenticated(player);

        assertTrue(transport.sent.contains(StateMessage.CHANNEL));

        transport.sent.clear();
        guard.unauthenticated(player);
        assertTrue(transport.sent.contains(StateMessage.CHANNEL));
    }

    @Test
    void promptsForRegistrationWhenThereIsNoAccount() {
        PreAuthGuard guard = guard();
        guard.join(UUID.randomUUID(), "Steve");

        assertTrue(players.messages.stream().anyMatch(message -> message.contains("/register")));
    }

    /** bridge.backend-guard: the backend is only reachable through the proxy. */
    @Test
    void kicksAConnectionThatDidNotComeThroughTheProxy() {
        directBackendBlocked = true;

        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        assertEquals(1, players.kicks.size());
        // Never tracked either, so nothing downstream has an opinion about them.
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));
    }

    /**
     * A premium account has no password, so freezing one whose session was taken away
     * leaves it stuck. Only a fresh connection can be verified by Mojang again.
     */
    @Test
    void kicksAPremiumAccountWhenItsSessionIsTakenAway() {
        api.account = new TestAccount(UUID.randomUUID(), "Steve", PALAccount.Type.PREMIUM);

        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        sessions.authenticated = true;
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));

        sessions.authenticated = false;
        guard.markedUnauthenticated(UUID.randomUUID(), "Steve");
        assertEquals(1, players.kicks.size());
    }

    /** An offline account can type its password, so it stays and is told to. */
    @Test
    void freezesAnOfflineAccountInsteadOfKickingIt() {
        api.account = new TestAccount(UUID.randomUUID(), "Steve", PALAccount.Type.OFFLINE);

        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");

        sessions.authenticated = true;
        assertFalse(guard.blocks(player, Restriction.MOVEMENT));

        sessions.authenticated = false;
        guard.markedUnauthenticated(UUID.randomUUID(), "Steve");

        assertTrue(players.kicks.isEmpty());
        assertTrue(guard.blocks(player, Restriction.MOVEMENT));
    }

    /** A logout is not a kick, whatever the account type is. */
    @Test
    void doesNotKickAPremiumAccountThatLoggedItselfOut() {
        api.account = new TestAccount(UUID.randomUUID(), "Steve", PALAccount.Type.PREMIUM);

        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");
        guard.unauthenticated(player);

        assertTrue(players.kicks.isEmpty());
    }

    @Test
    void forgetsThemOnQuit() {
        PreAuthGuard guard = guard();
        UUID player = UUID.randomUUID();
        guard.join(player, "Steve");
        guard.quit(player);

        assertFalse(guard.blocks(player, Restriction.MOVEMENT));
    }

    /**
     * The whole reason {@code join} takes a forwarded UUID at all: on an offline-mode
     * backend the connection's own UUID is derived from the name and never equal to the
     * real Mojang one, so without this a premium player's very first connection could
     * never pass {@code NativeIdentityResolverImpl}'s ownership check, forwarding or not.
     */
    @Test
    void usesTheForwardedRealUuidForPremiumIdentityInsteadOfTheLocalOne() {
        UUID offlineDerivedId = UUID.randomUUID();
        UUID realMojangId = UUID.randomUUID();
        FakePremium premium = new FakePremium();
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, realMojangId, "Notch", IdentityTrust.VERIFIED_SESSION);

        PreAuthGuard guard = premiumGuard(premium);
        guard.join(offlineDerivedId, "Notch", null, true, realMojangId);

        assertEquals(realMojangId, premium.lastRequest.getUniqueId());
        assertTrue(sessions.createdFor.contains(realMojangId));
        assertFalse(sessions.createdFor.contains(offlineDerivedId));
    }

    /** An untrusted (BungeeCord/Velocity-legacy) forwarded UUID must never be used this way. */
    @Test
    void ignoresAForwardedUuidThatWasNotTrusted() {
        UUID offlineDerivedId = UUID.randomUUID();
        UUID claimedId = UUID.randomUUID();
        FakePremium premium = new FakePremium();
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, offlineDerivedId, "Notch", IdentityTrust.VERIFIED_SESSION);

        PreAuthGuard guard = premiumGuard(premium);
        guard.join(offlineDerivedId, "Notch", null, false, claimedId);

        assertEquals(offlineDerivedId, premium.lastRequest.getUniqueId());
    }

    @NotNull
    private PreAuthGuard premiumGuard(@NotNull PremiumService premiumService) {
        FakeApi premiumApi = new FakeApi(sessions, premiumService);
        PremiumFlow flow = new PremiumFlow(
                premiumApi, TestOptions::defaults, () -> false,
                name -> {}, name -> {}, Logger.getLogger("PAL-test"));

        PreAuthGuard guard = new PreAuthGuard(
                premiumApi, proxy, PreAuthOptions.defaults(), Messages.defaults(), flow,
                name -> false, address -> directBackendBlocked, Logger.getLogger("PAL-test"));

        guard.bind(players, () -> false);
        proxy.setRealmListener(guard::realm);
        return guard;
    }

    // ---------- fakes ----------

    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class TestAccount implements PALAccount {

        @NotNull private final UUID uniqueId;
        @NotNull private final String name;
        @NotNull private final Type type;

        @NotNull @Override public Status getStatus() { return Status.REGISTERED; }
        @Nullable @Override public InetAddress getLastAddress() { return null; }
        @Nullable @Override public Instant getRegisteredAt() { return Instant.EPOCH; }
        @Nullable @Override public Instant getLastLoginAt() { return null; }
    }

    private static final class RecordingPlayers implements ModPlayers {

        private final List<String> messages = new ArrayList<>();
        private final List<String> kicks = new ArrayList<>();

        @Override public void execute(@NotNull Runnable task) { task.run(); }
        @Override public boolean isOnline(@NotNull UUID playerId) { return true; }
        @Override public void message(@NotNull UUID playerId, @NotNull String text) { messages.add(text); }
        @Override public void kick(@NotNull UUID playerId, @NotNull String reason) { kicks.add(reason); }
        @Nullable @Override public InetAddress addressOf(@NotNull UUID playerId) { return InetAddress.getLoopbackAddress(); }
        @Override public void anchor(@NotNull UUID playerId) { }
        @Override public void restore(@NotNull UUID playerId) { }
        @Override public void forget(@NotNull UUID playerId) { }
        @Override public void teleport(@NotNull UUID playerId, @NotNull RealmSpawn spawn) { }

        @Override
        public void effects(@NotNull UUID playerId, @NotNull Collection<RealmEffect> effects, @NotNull Collection<String> managed) { }

        @Override public void invulnerable(@NotNull UUID playerId, boolean invulnerable) { }
    }

    private static final class RecordingTransport implements MessageTransport {

        private final List<String> sent = new ArrayList<>();

        @Override public void register(@NotNull Sink sink) { }
        @Override public void unregister() { }

        @Override
        public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
            sent.add(channel);
        }
    }

    private static final class FakeSessions extends SessionService {

        private FakeSessions() { super(NO_API, null); }

        private boolean authenticated = false;
        private final java.util.Set<UUID> createdFor = new java.util.HashSet<>();

        @Override public boolean isAuthenticated(@NotNull UUID uniqueId) { return authenticated; }

        @Override
        public boolean isAuthenticated(@NotNull UUID uniqueId, @NotNull String name, @Nullable InetAddress address) {
            return authenticated;
        }

        @NotNull @Override
        public Optional<AuthSession> getSession(@NotNull UUID uniqueId) { return Optional.empty(); }

        @NotNull @Override
        public Optional<AuthSession> getSession(@NotNull UUID uniqueId, @NotNull String name, @Nullable InetAddress address) {
            return Optional.empty();
        }

        @NotNull @Override
        public CompletionStage<AuthSession> create(@NotNull PALAccount account, @NotNull AuthSource source, @Nullable InetAddress address) {
            authenticated = true;
            createdFor.add(account.getUniqueId());
            return CompletableFuture.completedFuture(null);
        }

        @Override public void invalidate(@NotNull UUID uniqueId) { authenticated = false; }

        @NotNull @Override
        public CompletionStage<Void> invalidateAsync(@NotNull UUID uniqueId) {
            authenticated = false;
            return CompletableFuture.completedFuture(null);
        }
    }

    private static final class FakePremium extends PremiumService {

        private FakePremium() { super(NO_API, null); }

        private IdentityResult identity = IdentityResult.unknown(IdentityProvider.NONE, "unset");
        private IdentityRequest lastRequest;

        @NotNull @Override
        public CompletionStage<IdentityResult> resolveIdentity(@NotNull IdentityRequest request) {
            lastRequest = request;
            return CompletableFuture.completedFuture(identity);
        }

        @NotNull @Override
        public CompletionStage<LookupResult> resolve(@NotNull String name, @NotNull InetAddress address) {
            throw new UnsupportedOperationException();
        }

        @Override public boolean isFastLoginAvailable() { return false; }
        @Override public boolean isNativeResolverAvailable() { return true; }
        @Override public boolean isBedrockDetectionAvailable() { return false; }
    }

    /** Only the services the guard actually reaches for are wired up. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class FakeApi implements PALApi {

        @Getter @NotNull private final SessionService sessionService;
        @Nullable private final PremiumService premiumServiceOverride;

        /** What findByName answers with. Null means nobody has registered that name. */
        private PALAccount account;

        private FakeApi(@NotNull SessionService sessionService) {
            this(sessionService, null);
        }

        @NotNull @Override public Platform getPlatform() { return Platform.FABRIC; }

        @NotNull @Override
        public AccountService getAccountService() {
            return new AccountService(NO_API, null) {

                @NotNull @Override
                public CompletionStage<Optional<PALAccount>> findById(@NotNull UUID uniqueId) {
                    return CompletableFuture.completedFuture(Optional.ofNullable(account));
                }

                @NotNull @Override
                public CompletionStage<Optional<PALAccount>> findByName(@NotNull String name) {
                    return CompletableFuture.completedFuture(Optional.ofNullable(account));
                }

                @NotNull @Override
                public CompletionStage<AccountResult> create(@NotNull AccountCreateRequest request) {
                    UUID uniqueId = request.getUniqueId() == null ? UUID.randomUUID() : request.getUniqueId();
                    account = new TestAccount(uniqueId, request.getName(), request.getType());
                    return CompletableFuture.completedFuture(AccountResult.success(account));
                }

                @NotNull @Override
                public CompletionStage<AccountResult> update(@NotNull PALAccount account) {
                    throw new UnsupportedOperationException();
                }

                @NotNull @Override
                public CompletionStage<AccountResult> delete(@NotNull UUID uniqueId) {
                    throw new UnsupportedOperationException();
                }

                @NotNull @Override
                public CompletionStage<Optional<AccountNameLock>> findLockByName(@NotNull String name) {
                    throw new UnsupportedOperationException();
                }

                @NotNull @Override
                public CompletionStage<AccountNameLock> lockName(@NotNull AccountNameLock lock) {
                    throw new UnsupportedOperationException();
                }

                @NotNull @Override
                public CompletionStage<Boolean> unlockName(@NotNull String name) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @NotNull @Override public Configuration getConfiguration() { throw new UnsupportedOperationException(); }
        /**
         * PremiumFlow registers through AuthService so a generated password behaves the
         * same here as on Bukkit. Only the account part matters to these tests, so the
         * double creates it and never generates anything.
         */
        @NotNull @Override
        public AuthService getAuthService() {
            FakeApi self = this;
            return new AuthService(NO_API, null) {

                @NotNull @Override
                public CompletionStage<VerifiedRegistration> registerVerified(
                        @NotNull AccountCreateRequest request, @NotNull PremiumOptions premium) {
                    return self.getAccountService().create(request).thenApply(result -> result.getAccount() == null
                            ? VerifiedRegistration.failed()
                            : VerifiedRegistration.of(result.getAccount(), null));
                }
            };
        }

        @NotNull @Override public StorageService getStorageService() { throw new UnsupportedOperationException(); }

        @NotNull @Override
        public PremiumService getPremiumService() {
            if (premiumServiceOverride == null) throw new UnsupportedOperationException();
            return premiumServiceOverride;
        }

        @NotNull @Override public BridgeService getBridgeService() { throw new UnsupportedOperationException(); }
        @NotNull @Override public IntegrationManager getIntegrationManager() { throw new UnsupportedOperationException(); }
        @Override public void reload() { }
    }
}
