package com.bitaspire.pal.mod.auth;

import com.bitaspire.pal.Configuration;
import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.PremiumOptions;
import com.bitaspire.pal.TestOptions;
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
import com.bitaspire.pal.premium.LookupResult;
import com.bitaspire.pal.premium.PremiumService;
import com.bitaspire.pal.session.AuthSession;
import com.bitaspire.pal.session.SessionService;
import com.bitaspire.pal.storage.StorageService;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Loader-free: the same auto-login decisions run on Forge, NeoForge, Fabric and Sponge. */
class PremiumFlowTest {

    /** Non-null placeholder for fakes that override every method they are asked for. */
    private static final PALApi NO_API = (PALApi) java.lang.reflect.Proxy.newProxyInstance(
            PALApi.class.getClassLoader(),
            new Class<?>[]{PALApi.class},
            (proxy, method, args) -> { throw new UnsupportedOperationException(method.getName()); });

    private static final UUID MOJANG_ID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeSessions sessions = new FakeSessions();
    private final FakePremium premium = new FakePremium();
    private final List<String> premiumNamesAdded = new ArrayList<>();
    private final List<String> premiumNamesRemoved = new ArrayList<>();

    private boolean loginGateEnabled = true;

    private PremiumFlow flow(PremiumOptions options) {
        return new PremiumFlow(
                new FakeApi(accounts, sessions, premium), () -> options, () -> loginGateEnabled,
                premiumNamesAdded::add, premiumNamesRemoved::add, Logger.getLogger("PAL-test"));
    }

    private PremiumFlow.Result result(PremiumOptions options, UUID playerId, String name, boolean verified) {
        return flow(options)
                .attempt(playerId, name, accounts.byName(name), null, verified)
                .toCompletableFuture().join();
    }

    @Nullable
    private PALAccount attempt(PremiumOptions options, UUID playerId, String name) {
        return result(options, playerId, name, true).getAccount();
    }

    /** A premium player who has never been here gets an account rather than a password prompt. */
    @Test
    void createsThePremiumAccountOnAFirstVerifiedJoin() {
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        PALAccount account = attempt(TestOptions.defaults(), MOJANG_ID, "Notch");

        assertNotNull(account);
        assertEquals(PALAccount.Type.PREMIUM, account.getType());
        assertEquals(MOJANG_ID, account.getUniqueId());
        assertTrue(sessions.created.contains(MOJANG_ID));
        assertTrue(premiumNamesAdded.contains("Notch"));
    }

    /** A name that merely exists on Mojang is not ownership, so it buys nothing. */
    @Test
    void refusesAnIdentityThatWasNotVerified() {
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", "not verified");

        assertNull(attempt(TestOptions.defaults(), MOJANG_ID, "Notch"));
        assertTrue(sessions.created.isEmpty());
        assertTrue(accounts.byName("Notch").isPresent() == false);
    }

    @Test
    void upgradesAnOfflineAccountOnlyWhenMojangVerifiedThatConnection() {
        accounts.put(new TestAccount(UUID.randomUUID(), "Notch", PALAccount.Type.OFFLINE));
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        PALAccount account = attempt(TestOptions.defaults(), MOJANG_ID, "Notch");

        assertNotNull(account);
        assertEquals(PALAccount.Type.PREMIUM, account.getType());
        assertEquals(MOJANG_ID, account.getUniqueId());
        // The offline account is gone: the name now belongs to whoever owns it.
        assertEquals(1, accounts.stored.size());
    }

    @Test
    void leavesAnOfflineAccountAloneOnAnUnverifiedIdentity() {
        UUID offlineId = UUID.randomUUID();
        accounts.put(new TestAccount(offlineId, "Notch", PALAccount.Type.OFFLINE));
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", "not verified");

        assertNull(attempt(TestOptions.defaults(), MOJANG_ID, "Notch"));
        assertEquals(PALAccount.Type.OFFLINE, accounts.stored.get(offlineId).getType());
        assertTrue(sessions.created.isEmpty());
    }

    @Test
    void leavesAnOfflineAccountAloneWhenTheUpgradeIsTurnedOff() {
        UUID offlineId = UUID.randomUUID();
        accounts.put(new TestAccount(offlineId, "Notch", PALAccount.Type.OFFLINE));
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        assertNull(attempt(TestOptions.premium(true, true, false), MOJANG_ID, "Notch"));
        assertEquals(PALAccount.Type.OFFLINE, accounts.stored.get(offlineId).getType());
    }

    /**
     * The whole reason accounts are matched by UUID. Mojang keeps the id and changes the
     * name, so the player has to land on the account they already had.
     */
    @Test
    void findsTheAccountByUuidAfterARenameAndMovesTheNameOver() {
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.PREMIUM));
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", IdentityTrust.VERIFIED_SESSION);

        PALAccount account = attempt(TestOptions.defaults(), MOJANG_ID, "NewName");

        assertNotNull(account);
        assertEquals(MOJANG_ID, account.getUniqueId());
        assertEquals("NewName", account.getName());
        assertEquals("NewName", accounts.stored.get(MOJANG_ID).getName());
        assertTrue(sessions.created.contains(MOJANG_ID));

        // The login gate reads names, so it has to hear about both halves of the move.
        assertTrue(premiumNamesRemoved.contains("OldName"));
        assertTrue(premiumNamesAdded.contains("NewName"));
        assertTrue(accounts.unlocked.contains("OldName"));
        assertTrue(accounts.locked.contains("NewName"));
    }

    /** Renaming on top of a name somebody else registered would collide on the name key. */
    @Test
    void refusesToRenameOntoANameAnotherAccountHolds() {
        UUID otherId = UUID.randomUUID();
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.PREMIUM));
        accounts.put(new TestAccount(otherId, "NewName", PALAccount.Type.PREMIUM));

        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", IdentityTrust.VERIFIED_SESSION);

        assertNull(attempt(TestOptions.defaults(), MOJANG_ID, "NewName"));
        assertEquals("OldName", accounts.stored.get(MOJANG_ID).getName());
        assertEquals("NewName", accounts.stored.get(otherId).getName());
        assertTrue(sessions.created.isEmpty());
    }

    @Test
    void keepsTheStoredNameWhenAnotherUuidLockedTheNewOne() {
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.PREMIUM));
        accounts.heldLock = AccountNameLock.premium("NewName", UUID.randomUUID(), "PAL");
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", IdentityTrust.VERIFIED_SESSION);

        PALAccount account = attempt(TestOptions.defaults(), MOJANG_ID, "NewName");

        assertNotNull(account);
        assertEquals("OldName", account.getName());
        assertEquals("OldName", accounts.stored.get(MOJANG_ID).getName());
        assertTrue(accounts.locked.isEmpty());
    }

    /**
     * The rename case the login gate cannot see coming: it only challenges names it has
     * stored, so the new one arrives unverified. Mojang already told us who owns it.
     */
    @Test
    void armsTheGateAndAsksForAReconnectWhenAPremiumAccountWasRenamed() {
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.PREMIUM));
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", "not challenged");

        PremiumFlow.Result result = result(TestOptions.defaults(), UUID.randomUUID(), "NewName", false);

        assertTrue(result.isReconnect());
        assertNull(result.getAccount());
        // Armed, so the next connection is decided by Mojang instead of by a password.
        assertTrue(premiumNamesAdded.contains("NewName"));
        // Nothing is renamed yet: that waits for the verified connection.
        assertEquals("OldName", accounts.stored.get(MOJANG_ID).getName());
    }

    /** Otherwise a server that cannot verify anyone would bounce the same player forever. */
    @Test
    void doesNotAskForAReconnectWhenTheStoredNameAlreadyMatches() {
        accounts.put(new TestAccount(MOJANG_ID, "Notch", PALAccount.Type.PREMIUM));
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", "not challenged");

        assertFalse(result(TestOptions.defaults(), UUID.randomUUID(), "Notch", false).isReconnect());
    }

    @Test
    void doesNotAskForAReconnectWithTheLoginGateOff() {
        loginGateEnabled = false;
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.PREMIUM));
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", "not challenged");

        assertFalse(result(TestOptions.defaults(), UUID.randomUUID(), "NewName", false).isReconnect());
        assertTrue(premiumNamesAdded.isEmpty());
    }

    /** An offline account is not somebody's renamed premium one. */
    @Test
    void doesNotAskForAReconnectForAnOfflineAccount() {
        accounts.put(new TestAccount(MOJANG_ID, "OldName", PALAccount.Type.OFFLINE));
        premium.identity = IdentityResult.claimedPremiumName(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "NewName", "not challenged");

        assertFalse(result(TestOptions.defaults(), UUID.randomUUID(), "NewName", false).isReconnect());
    }

    @Test
    void logsInAnAccountThatAlreadyMatchesWithoutTouchingIt() {
        accounts.put(new TestAccount(MOJANG_ID, "Notch", PALAccount.Type.PREMIUM));
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        assertNotNull(attempt(TestOptions.defaults(), MOJANG_ID, "Notch"));
        assertTrue(sessions.created.contains(MOJANG_ID));
        assertTrue(accounts.locked.isEmpty());
        assertTrue(accounts.unlocked.isEmpty());
    }

    @Test
    void doesNothingWhenPremiumIsOff() {
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        assertNull(attempt(TestOptions.disabled(), MOJANG_ID, "Notch"));
        assertFalse(premium.asked);
    }

    @Test
    void doesNothingWhenAutoLoginIsOff() {
        premium.identity = IdentityResult.verifiedPremium(
                IdentityProvider.PAL_NATIVE, MOJANG_ID, "Notch", IdentityTrust.VERIFIED_SESSION);

        assertNull(attempt(TestOptions.premium(true, false, true), MOJANG_ID, "Notch"));
        assertTrue(sessions.created.isEmpty());
    }

    /** The flow has to hand the resolver the answer the login handshake produced. */
    @Test
    void passesTheVerifiedConnectionThroughToTheResolver() {
        premium.identity = IdentityResult.offline(IdentityProvider.PAL_NATIVE, "Notch", "offline");

        flow(TestOptions.defaults())
                .attempt(MOJANG_ID, "Notch", Optional.empty(), null, false)
                .toCompletableFuture().join();
        assertFalse(premium.lastRequest.isServerOnlineMode());

        flow(TestOptions.defaults())
                .attempt(MOJANG_ID, "Notch", Optional.empty(), null, true)
                .toCompletableFuture().join();
        assertTrue(premium.lastRequest.isServerOnlineMode());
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

    private static final class FakeAccounts extends AccountService {

        private FakeAccounts() { super(NO_API, null); }

        private final Map<UUID, PALAccount> stored = new HashMap<>();
        private final List<String> locked = new ArrayList<>();
        private final List<String> unlocked = new ArrayList<>();
        private AccountNameLock heldLock;

        private void put(PALAccount account) {
            stored.put(account.getUniqueId(), account);
        }

        private Optional<PALAccount> byName(String name) {
            return stored.values().stream().filter(a -> a.getName().equalsIgnoreCase(name)).findFirst();
        }

        @NotNull @Override
        public CompletionStage<Optional<PALAccount>> findById(@NotNull UUID uniqueId) {
            return CompletableFuture.completedFuture(Optional.ofNullable(stored.get(uniqueId)));
        }

        @NotNull @Override
        public CompletionStage<Optional<PALAccount>> findByName(@NotNull String name) {
            return CompletableFuture.completedFuture(byName(name));
        }

        /** Refuses a taken name or id, the way AccountService does. */
        @NotNull @Override
        public CompletionStage<AccountResult> create(@NotNull AccountCreateRequest request) {
            UUID uniqueId = request.getUniqueId() == null ? UUID.randomUUID() : request.getUniqueId();

            Optional<PALAccount> taken = byName(request.getName());
            if (!taken.isPresent() && stored.containsKey(uniqueId)) taken = Optional.of(stored.get(uniqueId));
            if (taken.isPresent())
                return CompletableFuture.completedFuture(AccountResult.alreadyExists(taken.get()));

            TestAccount account = new TestAccount(uniqueId, request.getName(), request.getType());
            put(account);
            return CompletableFuture.completedFuture(AccountResult.success(account));
        }

        @NotNull @Override
        public CompletionStage<AccountResult> update(@NotNull PALAccount account) {
            put(account);
            return CompletableFuture.completedFuture(AccountResult.success(account));
        }

        @NotNull @Override
        public CompletionStage<AccountResult> delete(@NotNull UUID uniqueId) {
            PALAccount removed = stored.remove(uniqueId);
            return CompletableFuture.completedFuture(
                    removed == null ? AccountResult.notFound() : AccountResult.success(removed));
        }

        @NotNull @Override
        public CompletionStage<Optional<AccountNameLock>> findLockByName(@NotNull String name) {
            return CompletableFuture.completedFuture(Optional.ofNullable(heldLock));
        }

        @NotNull @Override
        public CompletionStage<AccountNameLock> lockName(@NotNull AccountNameLock lock) {
            locked.add(lock.getName());
            return CompletableFuture.completedFuture(lock);
        }

        @NotNull @Override
        public CompletionStage<Boolean> unlockName(@NotNull String name) {
            unlocked.add(name);
            return CompletableFuture.completedFuture(true);
        }
    }

    private static final class FakeSessions extends SessionService {

        private FakeSessions() { super(NO_API, null); }

        private final List<UUID> created = new ArrayList<>();
        private final List<UUID> invalidated = new ArrayList<>();

        @Override public boolean isAuthenticated(@NotNull UUID uniqueId) { return false; }

        @Override
        public boolean isAuthenticated(@NotNull UUID uniqueId, @NotNull String name, @Nullable InetAddress address) {
            return false;
        }

        @NotNull @Override
        public Optional<AuthSession> getSession(@NotNull UUID uniqueId) { return Optional.empty(); }

        @NotNull @Override
        public Optional<AuthSession> getSession(@NotNull UUID uniqueId, @NotNull String name, @Nullable InetAddress address) {
            return Optional.empty();
        }

        @NotNull @Override
        public CompletionStage<AuthSession> create(@NotNull PALAccount account, @NotNull AuthSource source, @Nullable InetAddress address) {
            created.add(account.getUniqueId());
            return CompletableFuture.completedFuture(null);
        }

        @Override public void invalidate(@NotNull UUID uniqueId) { invalidated.add(uniqueId); }

        @NotNull @Override
        public CompletionStage<Void> invalidateAsync(@NotNull UUID uniqueId) {
            invalidated.add(uniqueId);
            return CompletableFuture.completedFuture(null);
        }
    }

    private static final class FakePremium extends PremiumService {

        private FakePremium() { super(NO_API, null); }

        private IdentityResult identity = IdentityResult.unknown(IdentityProvider.NONE, "unset");
        private IdentityRequest lastRequest;
        private boolean asked;

        @NotNull @Override
        public CompletionStage<IdentityResult> resolveIdentity(@NotNull IdentityRequest request) {
            asked = true;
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

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class FakeApi implements PALApi {

        @Getter @NotNull private final AccountService accountService;
        @Getter @NotNull private final SessionService sessionService;
        @Getter @NotNull private final PremiumService premiumService;

        @NotNull @Override public Platform getPlatform() { return Platform.FABRIC; }

        @NotNull @Override public Configuration getConfiguration() { throw new UnsupportedOperationException(); }

        /**
         * PremiumFlow registers through AuthService so a generated password behaves the
         * same here as on Bukkit. Only the account part matters to these tests, so the
         * double creates it and never generates anything.
         */
        @NotNull @Override
        public AuthService getAuthService() {
            return new AuthService(NO_API, null) {

                @NotNull @Override
                public CompletionStage<VerifiedRegistration> registerVerified(
                        @NotNull AccountCreateRequest request, @NotNull PremiumOptions premium) {
                    return accountService.create(request).thenApply(result -> result.getAccount() == null
                            ? VerifiedRegistration.failed()
                            : VerifiedRegistration.of(result.getAccount(), null));
                }
            };
        }

        @NotNull @Override public StorageService getStorageService() { throw new UnsupportedOperationException(); }
        @NotNull @Override public BridgeService getBridgeService() { throw new UnsupportedOperationException(); }
        @NotNull @Override public IntegrationManager getIntegrationManager() { throw new UnsupportedOperationException(); }
        @Override public void reload() { }
    }
}
