package com.bitaspire.pal.mod.auth;

import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.mod.Messages;
import com.bitaspire.pal.mod.net.ProxyMessages;
import com.bitaspire.pal.wire.Realm;
import com.bitaspire.pal.wire.StateMessage;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * What a player may do before they authenticate, for every modded loader at once.
 *
 * <p>The loader intercepts an action and asks {@link #blocks(UUID, Restriction)}; this
 * decides. Nothing in here touches Minecraft, so the same state machine runs on Forge,
 * NeoForge, Fabric and Sponge, and can be unit tested without any of them.
 *
 * <p>The realm comes from the proxy over {@code pal:realm}. A server with no proxy in
 * front never hears one and stays on {@code auth}, which is what a single server wants.
 */
public final class PreAuthGuard {

    private static final long WARNING_INTERVAL = 2000L;

    private final PALApi api;
    private final ProxyMessages proxy;
    private final PremiumFlow premium;
    private final Predicate<String> verifiedByProtocol;
    private final Predicate<InetAddress> directBackendBlocked;
    private final Logger logger;

    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final Map<UUID, Realm> realms = new ConcurrentHashMap<>();
    private final Map<UUID, ScheduledFuture<?>> timeouts = new ConcurrentHashMap<>();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "PAL-preauth");
        thread.setDaemon(true);
        return thread;
    });

    private volatile PreAuthOptions options;
    @Getter
    @NotNull
    private volatile Messages messages;
    private volatile ModPlayers players = ModPlayers.NONE;
    private volatile BooleanSupplier onlineMode = () -> false;

    /**
     * @param verifiedByProtocol   whether that name got in through the vanilla encryption
     *                             handshake, which is what proves ownership on a mod
     * @param directBackendBlocked whether a connection from that address has to be refused
     *                             because it did not come through the proxy
     */
    public PreAuthGuard(
            @NotNull PALApi api,
            @NotNull ProxyMessages proxy,
            @NotNull PreAuthOptions options,
            @NotNull Messages messages,
            @NotNull PremiumFlow premium,
            @NotNull Predicate<String> verifiedByProtocol,
            @NotNull Predicate<InetAddress> directBackendBlocked,
            @NotNull Logger logger
    ) {
        this.api = api;
        this.proxy = proxy;
        this.options = options;
        this.messages = messages;
        this.premium = premium;
        this.verifiedByProtocol = verifiedByProtocol;
        this.directBackendBlocked = directBackendBlocked;
        this.logger = logger;
    }

    /**
     * Hands the guard the loader's own player handling. Until this is called it decides
     * nothing, which is what keeps a half-wired loader from freezing everyone.
     *
     * @param onlineMode the server's own online-mode: with it on, Mojang verified everyone
     */
    public void bind(@NotNull ModPlayers players, @NotNull BooleanSupplier onlineMode) {
        this.players = players;
        this.onlineMode = onlineMode;
    }

    public void reload(@NotNull PreAuthOptions options, @NotNull Messages messages) {
        this.options = options;
        this.messages = messages;
    }

    public void shutdown() {
        for (ScheduledFuture<?> timeout : timeouts.values()) timeout.cancel(false);
        timeouts.clear();
        states.clear();
        realms.clear();
        scheduler.shutdownNow();
    }

    // ---------- connection ----------

    /** Called from the server thread when a player finishes joining. */
    public void join(@NotNull UUID playerId, @NotNull String name) {
        join(playerId, name, null, false, null);
    }

    /**
     * Same as {@link #join(UUID, String)}, plus what a Velocity/BungeeCord forwarding
     * handshake said about this connection, if the loader read one.
     *
     * @param forwardedAddress  the real client address the proxy vouched for, preferred
     *                          over the socket for the rest of the session
     * @param forwardedTrust    whether that came from a signed handshake (Velocity modern),
     *                          which counts as proof of Mojang ownership the same way the
     *                          vanilla encryption handshake does. Never true for the
     *                          unsigned BungeeCord/Velocity-legacy format.
     * @param forwardedUniqueId the player's real Mojang UUID, when {@code forwardedTrust}
     *                          is what proves it. {@code playerId} is whatever this backend
     *                          assigned on its own &mdash; on an offline-mode server, that
     *                          is derived from the name and never equal to the real one, so
     *                          this is what premium auto-login needs to recognise a first
     *                          connection instead of just a returning one. Ignored unless
     *                          {@code forwardedTrust} is true: an unverified handshake
     *                          cannot be allowed to name whose account this session opens.
     */
    public void join(
            @NotNull UUID playerId, @NotNull String name,
            @Nullable InetAddress forwardedAddress, boolean forwardedTrust, @Nullable UUID forwardedUniqueId) {
        // The socket address on purpose, not the forwarded one: this asks where the
        // connection physically came from, and a proxy has not spoken for it yet.
        InetAddress socket = players.addressOf(playerId);
        if (socket != null && directBackendBlocked.test(socket)) {
            players.kick(playerId, messages.get("pre-auth.proxy-required"));
            return;
        }

        PlayerState state = new PlayerState(name);
        state.forwardedAddress = forwardedAddress;
        state.forwardedTrust = forwardedTrust;
        state.forwardedUniqueId = forwardedTrust ? forwardedUniqueId : null;
        states.put(playerId, state);

        players.anchor(playerId);
        applyRealm(playerId, realmOf(playerId));
        scheduleTimeout(playerId);
        loadAccount(playerId, state);
    }

    public void quit(@NotNull UUID playerId) {
        states.remove(playerId);
        realms.remove(playerId);
        cancelTimeout(playerId);
        players.forget(playerId);
    }

    /** A proxy said which realm this server plays for that player. */
    public void realm(@NotNull UUID playerId, @NotNull Realm realm) {
        if (realm == Realm.AUTO) return;

        realms.put(playerId, realm);
        if (states.containsKey(playerId)) players.execute(() -> applyRealm(playerId, realm));
    }

    @NotNull
    public Realm realmOf(@NotNull UUID playerId) {
        Realm realm = realms.get(playerId);
        if (realm != null && realm != Realm.AUTO) return realm;

        Realm proxyRealm = proxy.realmOf(playerId);
        if (proxyRealm != Realm.AUTO) return proxyRealm;

        Realm configured = options.getDefaultRealm();
        if (configured != Realm.AUTO) return configured;

        PlayerState state = states.get(playerId);
        return state != null && state.authenticated ? Realm.LOBBY : Realm.AUTH;
    }

    // ---------- decisions ----------

    /**
     * Whether the action has to be refused, warning the player when it does.
     *
     * <p>Called from the server thread, once per intercepted packet: everything it reads
     * is in memory and nothing here waits on the database.
     */
    public boolean blocks(@NotNull UUID playerId, @NotNull Restriction restriction) {
        PlayerState state = states.get(playerId);
        // Nobody the guard has seen join: a loader that intercepts something during the
        // login phase gets no opinion rather than a refusal.
        if (state == null) return false;

        // The realm first, the session second: a lobby realm restricts nothing, and this
        // runs once per packet, so the cheap question is the one worth asking first.
        if (!options.realm(realmOf(playerId)).restricts(restriction)) return false;

        if (isAuthenticated(playerId, state)) {
            if (!state.authenticated) markAuthenticated(playerId, state, true);
            return false;
        }

        if (state.authenticated) markUnauthenticated(playerId, state, "auth.session-expired");

        warn(playerId, state, restriction.getMessage());
        return true;
    }

    /** Same as {@link #blocks}, plus the realm's allow-list. {@code command} may keep its slash. */
    public boolean blocksCommand(@NotNull UUID playerId, @NotNull String command) {
        PlayerState state = states.get(playerId);
        if (state == null) return false;
        if (options.realm(realmOf(playerId)).allows(command)) return false;

        return blocks(playerId, Restriction.COMMANDS);
    }

    /** Undoes a movement the loader already let through, for the loaders that cannot cancel it. */
    public void restore(@NotNull UUID playerId) {
        players.restore(playerId);
    }

    public boolean isAuthenticated(@NotNull UUID playerId) {
        PlayerState state = states.get(playerId);
        return state != null && isAuthenticated(playerId, state);
    }

    // ---------- transitions ----------

    /** A login, a registration or a proxy session: the player is in. Safe from any thread. */
    public void authenticated(@NotNull UUID playerId) {
        players.execute(() -> {
            PlayerState state = states.get(playerId);
            if (state == null) return;

            state.registered = true;
            markAuthenticated(playerId, state, true);
            resolveAccountId(playerId, state);
        });
    }

    /** A logout or an expired session: back to the auth realm. Safe from any thread. */
    public void unauthenticated(@NotNull UUID playerId) {
        players.execute(() -> {
            PlayerState state = states.get(playerId);
            if (state != null) markUnauthenticated(playerId, state, null);
        });
    }

    /**
     * The core saying an account is in, by name rather than by connection: a session the
     * proxy published through the bridge arrives this way, not through a command.
     */
    public void markedAuthenticated(@NotNull UUID accountId, @NotNull String name) {
        withPlayer(name, (playerId, state) -> {
            state.registered = true;
            state.accountId = accountId;
            markAuthenticated(playerId, state, true);
        });
    }

    /** The core saying an account is out: a force-logout, a password reset, an expiry. */
    public void markedUnauthenticated(@NotNull UUID accountId, @NotNull String name) {
        withPlayer(name, (playerId, state) -> markUnauthenticated(playerId, state, "auth.session-expired"));
    }

    private void withPlayer(@NotNull String name, @NotNull BiConsumer<UUID, PlayerState> action) {
        players.execute(() -> {
            for (Map.Entry<UUID, PlayerState> entry : states.entrySet()) {
                if (!entry.getValue().name.equalsIgnoreCase(name)) continue;

                action.accept(entry.getKey(), entry.getValue());
                return;
            }
        });
    }

    /**
     * A session belongs to the account, whose id is not always the player's: a name that
     * was registered offline and later verified as premium keeps the account it had. The
     * command only knows it succeeded, so the id is looked up afterwards.
     */
    private void resolveAccountId(@NotNull UUID playerId, @NotNull PlayerState state) {
        if (state.accountId != null) return;

        api.getAccountService().findByName(state.name).whenComplete((account, error) -> {
            if (error == null && account.isPresent() && states.get(playerId) == state)
                state.accountId = account.get().getUniqueId();
        });
    }

    // ---------- internals ----------

    private void loadAccount(@NotNull UUID playerId, @NotNull PlayerState state) {
        api.getAccountService().findByName(state.name).whenComplete((account, error) -> players.execute(() -> {
            if (states.get(playerId) != state || !players.isOnline(playerId)) return;

            if (error != null) {
                logger.warning("Could not load the account of " + state.name + ": " + error.getMessage());
                prompt(playerId, state);
                return;
            }

            if (account.isPresent()) {
                state.registered = true;
                state.accountId = account.get().getUniqueId();
                state.premium = account.get().getType() != PALAccount.Type.OFFLINE;
            }

            if (isAuthenticated(playerId, state)) {
                markAuthenticated(playerId, state, true);
                return;
            }

            // Even with no account: a verified premium player who has never been here
            // gets one made for them rather than being asked to pick a password.
            autoLogin(playerId, state, account);
        }));
    }

    /**
     * Logs in a player Mojang vouched for, and prompts for a password when it cannot.
     *
     * <p>Ownership comes from the login mixin: it asks for encryption when the name is a
     * stored premium account, and vanilla itself refuses the connection when Mojang does
     * not confirm the session. A name lookup is never proof on its own, which is why
     * {@link PremiumFlow} is handed that answer rather than asked to guess it.
     */
    private void autoLogin(@NotNull UUID playerId, @NotNull PlayerState state, @NotNull Optional<PALAccount> current) {
        boolean verified = onlineMode.getAsBoolean() || state.forwardedTrust
                || proxy.wasVerified(playerId) || verifiedByProtocol.test(state.name);

        // A trusted forwarded UUID is the real Mojang one; playerId is whatever this
        // backend assigned on its own, which on an offline-mode server never matches it.
        // Without this, PremiumFlow's ownership check compares the wrong UUID and a
        // premium player's very first connection can never pass it, forwarding or not.
        UUID identityId = state.forwardedTrust && state.forwardedUniqueId != null
                ? state.forwardedUniqueId : playerId;

        premium.attempt(identityId, state.name, current, address(playerId), verified)
                .whenComplete((result, error) -> players.execute(() -> {
                    if (states.get(playerId) != state || !players.isOnline(playerId)) return;

                    if (error != null)
                        logger.warning("Premium auto-login failed for " + state.name + ": " + error.getMessage());

                    // They renamed and this connection was never challenged for it. The
                    // gate is armed now, so the next one can be decided by Mojang.
                    if (result != null && result.isReconnect()) {
                        states.remove(playerId);
                        cancelTimeout(playerId);
                        players.kick(playerId, messages.get("auth.reconnect-to-verify"));
                        return;
                    }

                    PALAccount account = result == null ? null : result.getAccount();
                    if (account == null) {
                        logger.info(who(playerId, state) + " must "
                                + (state.registered ? "log in" : "register") + ".");
                        prompt(playerId, state);
                        return;
                    }

                    logger.info(who(playerId, state) + " was auto-logged in as " + account.getType() + ".");

                    state.registered = true;
                    state.accountId = account.getUniqueId();
                    state.premium = true;
                    markAuthenticated(playerId, state, true);

                    players.message(playerId, messages.get("premium.auto-login",
                            "player", account.getName(),
                            "type", account.getType().name().toLowerCase(Locale.ROOT)));

                    // The one moment this can be shown. PAL registered the account for them
                    // and nothing stores the password in the clear, so if they miss it here
                    // it is gone and only an admin reset brings it back.
                    String password = result.getPassword();
                    if (password != null) {
                        players.message(playerId, messages.get("premium.auto-registered",
                                "player", account.getName(),
                                "password", password));
                    }
                }));
    }

    private void markAuthenticated(@NotNull UUID playerId, @NotNull PlayerState state, boolean publish) {
        state.authenticated = true;
        cancelTimeout(playerId);
        players.invulnerable(playerId, false);

        if (realmOf(playerId) == Realm.AUTH) {
            realms.put(playerId, Realm.LOBBY);
            applyRealm(playerId, Realm.LOBBY);
        } else {
            applyRealm(playerId, realmOf(playerId));
        }

        if (publish) proxy.publish(playerId, StateMessage.State.AUTHENTICATED);
    }

    /**
     * @param message null when they asked for this themselves, so a logout does not turn
     *                into a kick. Anything else is the session being taken away from them.
     */
    private void markUnauthenticated(@NotNull UUID playerId, @NotNull PlayerState state, @Nullable String message) {
        // A premium account has no password to log back in with, so freezing one here
        // leaves it stuck. Only a fresh connection can be verified by Mojang again.
        if (message != null && state.premium) {
            states.remove(playerId);
            realms.remove(playerId);
            cancelTimeout(playerId);
            proxy.publish(playerId, StateMessage.State.UNAUTHENTICATED);
            players.kick(playerId, messages.get("auth.reconnect-to-verify"));
            return;
        }

        state.authenticated = false;
        realms.put(playerId, Realm.AUTH);
        applyRealm(playerId, Realm.AUTH);
        players.anchor(playerId);
        scheduleTimeout(playerId);
        proxy.publish(playerId, StateMessage.State.UNAUTHENTICATED);

        if (message != null) warn(playerId, state, message);
        else prompt(playerId, state);
    }

    private void applyRealm(@NotNull UUID playerId, @NotNull Realm realm) {
        RealmProfile profile = options.realm(realm);

        players.invulnerable(playerId, profile.restricts(Restriction.DAMAGE));
        players.effects(playerId, profile.getEffects(), options.getManagedEffects());
        if (profile.getSpawn().isEnabled()) {
            players.teleport(playerId, profile.getSpawn());
            players.anchor(playerId);
        }
    }

    private boolean isAuthenticated(@NotNull UUID playerId, @NotNull PlayerState state) {
        InetAddress address = address(playerId);

        if (state.accountId != null
                && api.getSessionService().isAuthenticated(state.accountId, state.name, address)) return true;

        return api.getSessionService().isAuthenticated(playerId, state.name, address);
    }

    @Nullable
    private InetAddress address(@NotNull UUID playerId) {
        InetAddress forwarded = proxy.addressOf(playerId);
        if (forwarded != null) return forwarded;

        PlayerState state = states.get(playerId);
        if (state != null && state.forwardedAddress != null) return state.forwardedAddress;

        return players.addressOf(playerId);
    }

    @NotNull
    private String who(@NotNull UUID playerId, @NotNull PlayerState state) {
        InetAddress address = address(playerId);
        return state.name + " (" + (address == null ? "unknown address" : address.getHostAddress()) + ")";
    }

    private void prompt(@NotNull UUID playerId, @NotNull PlayerState state) {
        players.message(playerId, messages.get(state.registered ? "auth.prompt-login" : "auth.prompt-register"));
        state.lastWarningAt = System.currentTimeMillis();
    }

    private void warn(@NotNull UUID playerId, @NotNull PlayerState state, @NotNull String key) {
        long now = System.currentTimeMillis();
        if (now - state.lastWarningAt < WARNING_INTERVAL) return;

        state.lastWarningAt = now;
        players.message(playerId, messages.get(key));
    }

    private void scheduleTimeout(@NotNull UUID playerId) {
        int seconds = options.getTimeoutSeconds();
        if (seconds <= 0 || timeouts.containsKey(playerId)) return;

        timeouts.put(playerId, scheduler.schedule(
                () -> players.execute(() -> timeout(playerId)), seconds, TimeUnit.SECONDS));
    }

    private void timeout(@NotNull UUID playerId) {
        timeouts.remove(playerId);

        PlayerState state = states.get(playerId);
        if (state == null || !players.isOnline(playerId)) return;
        if (isAuthenticated(playerId, state)) return;

        if (!options.isKickOnTimeout()) {
            state.lastWarningAt = 0L;
            warn(playerId, state, "auth.timed-out");
            return;
        }

        states.remove(playerId);
        logger.info(who(playerId, state) + " was kicked for not authenticating in time.");
        players.kick(playerId, messages.get("auth.timed-out"));
    }

    private void cancelTimeout(@NotNull UUID playerId) {
        ScheduledFuture<?> timeout = timeouts.remove(playerId);
        if (timeout != null) timeout.cancel(false);
    }

    /** Everything the guard remembers about one connected player. */
    private static final class PlayerState {

        private final String name;

        @Nullable
        private UUID accountId;

        private boolean registered;
        private boolean authenticated;
        /** Premium or Bedrock: an account whose owner never picked a password. */
        private boolean premium;
        private long lastWarningAt;

        @Nullable
        private InetAddress forwardedAddress;
        private boolean forwardedTrust;
        @Nullable
        private UUID forwardedUniqueId;

        private PlayerState(@NotNull String name) {
            this.name = name;
        }
    }
}
