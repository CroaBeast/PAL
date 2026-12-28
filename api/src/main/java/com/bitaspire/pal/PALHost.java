package com.bitaspire.pal;

import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.auth.AuthSource;
import com.bitaspire.pal.identity.IdentityResolver;
import com.bitaspire.pal.protocol.ProtocolIdentity;
import com.bitaspire.pal.session.AuthSession;
import com.bitaspire.pal.storage.StorageType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.net.InetAddress;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Logger;

/**
 * What the core needs from the platform. Implemented by the Bukkit plugin
 * and by the Forge mod.
 */
public interface PALHost {

    @NotNull
    Logger getLogger();

    @NotNull
    File getDataFolder();

    @NotNull
    StorageSettings loadStorageSettings() throws Exception;

    @NotNull
    AuthOptions loadAuthOptions();

    @NotNull
    BridgeOptions loadBridgeOptions();

    @NotNull
    TwoFactorOptions loadTwoFactorOptions();

    @NotNull
    SessionOptions loadSessionOptions();

    @NotNull
    PremiumOptions loadPremiumOptions();

    /** Registers the JDBC driver in DriverManager, or throws if it cannot. */
    void loadDriver(@NotNull StorageType type) throws SQLException;

    // Notifications. Bukkit turns them into events; other platforms do their own thing.

    default void onAccountCreated(@NotNull PALAccount account) {}

    default void onAccountDeleted(@NotNull PALAccount account) {}

    default void onSessionCreated(@NotNull PALAccount account, @NotNull AuthSession session) {}

    default void onSessionInvalidated(@NotNull AuthSession session) {}

    /**
     * Platform-specific identity resolvers, tried before the native Mojang one.
     * Bukkit contributes Floodgate and FastLogin; neither exists on Forge.
     */
    @NotNull
    default List<IdentityResolver> platformIdentityResolvers(@NotNull PremiumOptions options) {
        return Collections.emptyList();
    }

    /**
     * The Mojang identity the platform's own login handshake proved for this name, consumed on read.
     */
    @Nullable
    default ProtocolIdentity consumeVerified(@NotNull String name) {
        return null;
    }

    default void markAuthenticated(@NotNull PALAccount account) {}

    default void markUnauthenticated(@NotNull UUID accountId, @NotNull String name) {}

    @NotNull
    default CompletionStage<Boolean> beginTwoFactorLogin(
            @NotNull UUID playerId, @NotNull String playerName, @NotNull PALAccount account,
            @NotNull AuthSource source, @Nullable InetAddress address) {
        return CompletableFuture.completedFuture(false);
    }
}
