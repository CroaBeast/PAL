package com.bitaspire.pal.bridge;

import com.bitaspire.pal.AbstractService;
import com.bitaspire.pal.BridgeOptions;
import com.bitaspire.pal.PALApi;
import com.bitaspire.pal.PALHost;
import com.bitaspire.pal.Throwables;
import com.bitaspire.pal.storage.StorageType;
import com.bitaspire.pal.wire.MessageSigner;
import com.bitaspire.pal.wire.RedisClient;
import lombok.AccessLevel;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;

public class BridgeService extends AbstractService {

    @NotNull
    private final PALHost host;

    private final Map<UUID, BridgeSession> publishedSessions = new ConcurrentHashMap<>();

    @Getter
    private boolean enabled = false;

    @Getter
    @NotNull
    private Mode mode = Mode.DISABLED;

    private boolean sqliteAdvice = true;
    private int sqliteCap = 4;
    private int servers = 1;
    private boolean warnedSqliteNetwork = false;
    private boolean requireSecret = true;
    private String secret = "change-me";
    @Getter
    @NotNull
    private String authServer = "auth";
    private String redisUri = "redis://localhost:6379/0";
    private String redisPrefix = "pal:";
    private String redisChannel = "pal:auth";
    private RedisClient redisClient;
    private BridgeSessionWire wire;
    private ExecutorService executor;
    private boolean backendGuard = false;
    private Set<String> proxyAddresses = new HashSet<>();

    public BridgeService(@NotNull PALApi api, @NotNull PALHost host) {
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
        BridgeOptions options = host.loadBridgeOptions();

        enabled = options.isEnabled();
        mode = options.getMode();
        servers = options.getServers();
        sqliteAdvice = options.isSqliteAdvice();
        sqliteCap = options.getSqliteCap();
        authServer = options.getAuthServer();
        requireSecret = options.isRequireSecret();
        secret = options.getSecret();
        redisUri = options.getRedisUri();
        redisPrefix = options.getRedisPrefix();
        redisChannel = options.getRedisChannel();
        backendGuard = options.isBackendGuard();
        proxyAddresses = options.getProxyAddresses();
        redisClient = mode == Mode.REDIS ? new RedisClient(redisUri) : null;
        wire = mode == Mode.REDIS || mode == Mode.DATABASE
                ? new BridgeSessionWire(secret, requireSecret)
                : null;

        if (executor == null || executor.isShutdown()) {
            executor = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "PAL Bridge");
                thread.setDaemon(true);
                return thread;
            });
        }

        if (!enabled) publishedSessions.clear();
        warnIfSQLiteNetwork();
        warnIfSecretInvalid();
        warnIfUnsupportedMode();
    }

    @Override
    public boolean unregister() {
        publishedSessions.clear();
        if (executor != null) executor.shutdownNow();
        executor = null;
        return super.unregister();
    }

    @NotNull
    public CompletionStage<Void> publishSession(@NotNull BridgeSession session) {
        if (!enabled) return CompletableFuture.completedFuture(null);

        publishedSessions.put(session.getUniqueId(), session);
        if (mode != Mode.REDIS) return CompletableFuture.completedFuture(null);
        if (!canUseSignedBridge()) return CompletableFuture.completedFuture(null);

        return CompletableFuture.runAsync(() -> {
            try {
                String payload = wire.encode(session, authServer);
                long ttl = ttl(session);

                redisClient.set(sessionKey(session.getUniqueId()), payload, ttl);
                redisClient.set(nameKey(session.getName()), payload, ttl);
                redisClient.publish(redisChannel, payload);
            } catch (IOException exception) {
                host.getLogger().log(Level.WARNING, "Could not publish PAL bridge session: " + exception.getMessage());
            }
        }, executor);
    }

    @NotNull
    public CompletionStage<Void> invalidateSession(@NotNull UUID uniqueId) {
        if (!enabled) return CompletableFuture.completedFuture(null);
        BridgeSession previous = publishedSessions.remove(uniqueId);
        if (mode != Mode.REDIS) return CompletableFuture.completedFuture(null);
        if (!canUseSignedBridge()) return CompletableFuture.completedFuture(null);

        return CompletableFuture.runAsync(() -> {
            try {
                redisClient.del(sessionKey(uniqueId));
                if (previous != null) redisClient.del(nameKey(previous.getName()));
                redisClient.publish(redisChannel, wire.encodeDelete(uniqueId));
            } catch (IOException exception) {
                host.getLogger().log(Level.WARNING, "Could not invalidate PAL bridge session: " + exception.getMessage());
            }
        }, executor);
    }

    @NotNull
    public Optional<BridgeSession> getPublishedSession(@NotNull UUID uniqueId) {
        return Optional.ofNullable(publishedSessions.get(uniqueId));
    }

    @Nullable
    public String encodeSession(@NotNull BridgeSession session) {
        if (!enabled || wire == null || !canUseSignedBridge()) return null;
        return wire.encode(session, authServer);
    }

    @NotNull
    public CompletionStage<Optional<BridgeSession>> findSession(@NotNull UUID uniqueId, @NotNull String name) {
        if (!enabled || !canUseSignedBridge()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        if (mode == Mode.DATABASE) {
            return api.getStorageService().findBridgePayload(uniqueId, name)
                    .thenApply(payload -> payload.flatMap(wire::decodeSession))
                    .exceptionally(throwable -> {
                        host.getLogger().log(Level.WARNING, "Could not read PAL database bridge session: " + Throwables.rootMessage(throwable));
                        return Optional.empty();
                    });
        }

        if (mode != Mode.REDIS) return CompletableFuture.completedFuture(Optional.empty());

        return CompletableFuture.supplyAsync(() -> {
            try {
                Optional<BridgeSession> byId = wire.decodeSession(redisClient.get(sessionKey(uniqueId)));
                if (byId.isPresent()) return byId;

                return wire.decodeSession(redisClient.get(nameKey(name)));
            } catch (IOException exception) {
                host.getLogger().log(Level.WARNING, "Could not read PAL bridge session: " + exception.getMessage());
                return Optional.empty();
            }
        }, executor);
    }

    public boolean blocksDirectBackend(@NotNull InetAddress address) {
        return backendGuard && !proxyAddresses.contains(address.getHostAddress().toLowerCase(java.util.Locale.ROOT));
    }

    private void warnIfSQLiteNetwork() {
        if (!enabled || !sqliteAdvice || warnedSqliteNetwork) return;
        if (api.getStorageService().getType() != StorageType.SQLITE) return;
        if (servers < sqliteCap) return;

        warnedSqliteNetwork = true;
        host.getLogger().warning("PAL is using SQLite in network mode with " + servers + " configured servers.");
        host.getLogger().warning("SQLite is fine for a limited auth-server setup, but shared remote SQL is recommended for " + sqliteCap + "+ servers.");
    }

    private void warnIfSecretInvalid() {
        if (!enabled || mode != Mode.REDIS || canUseSignedBridge()) return;
        host.getLogger().warning("PAL bridge Redis mode requires a non-default bridge.sec.secret shared with the proxy.");
    }

    private void warnIfUnsupportedMode() {
        if (!enabled || mode == Mode.REDIS || mode == Mode.DATABASE || mode == Mode.DISABLED) return;
        if (mode == Mode.MEMORY) {
            host.getLogger().warning("PAL bridge MEMORY mode is local-only. Use DATABASE or REDIS for Bukkit <-> proxy sessions.");
            return;
        }

        host.getLogger().warning("PAL bridge mode " + mode + " is not available in this build. Use DATABASE or REDIS for Bukkit <-> proxy sessions.");
    }

    /**
     * A bridge with no usable secret stays off even when require-secret is disabled.
     *
     * <p>Turning the requirement off used to leave an empty secret in play, which signed
     * nothing and made every publish throw out of sight. The codec would now read that as
     * "accept unsigned", so the gate refuses it here instead.
     */
    private boolean canUseSignedBridge() {
        return MessageSigner.hasUsableSecret(secret);
    }

    private long ttl(@NotNull BridgeSession session) {
        return session.getExpiresAt() == null
                ? 0L
                : Math.max(1L, session.getExpiresAt().toEpochMilli() - System.currentTimeMillis());
    }

    @NotNull
    private String sessionKey(@NotNull UUID uniqueId) {
        return redisPrefix + "session:" + uniqueId;
    }

    @NotNull
    private String nameKey(@NotNull String name) {
        return redisPrefix + "name:" + name.toLowerCase(java.util.Locale.ROOT);
    }

    public enum Mode {
        DISABLED,
        MEMORY,
        DATABASE,
        STORAGE,
        REDIS,
        PLUGIN_MESSAGE;

        public static Mode from(String value) {
            if (value == null) return DISABLED;

            String normalized = value.trim().toUpperCase().replace('-', '_');
            if ("DB".equals(normalized) || "SQL".equals(normalized) || "STORAGE".equals(normalized))
                return DATABASE;

            if ("IN_MEMORY".equals(normalized) || "LOCAL".equals(normalized)) return MEMORY;

            try {
                return valueOf(normalized);
            } catch (IllegalArgumentException ignored) {
                return DISABLED;
            }
        }
    }

    @NotNull
    private static Set<String> strings(Object value) {
        Set<String> result = new HashSet<>();
        if (value instanceof Collection) {
            for (Object entry : (Collection<?>) value) {
                if (entry != null && !String.valueOf(entry).trim().isEmpty()) {
                    result.add(String.valueOf(entry).trim().toLowerCase(java.util.Locale.ROOT));
                }
            }
            return result;
        }

        if (value != null) {
            for (String entry : String.valueOf(value).split(",")) {
                if (!entry.trim().isEmpty()) result.add(entry.trim().toLowerCase(java.util.Locale.ROOT));
            }
        }

        return result;
    }
}
