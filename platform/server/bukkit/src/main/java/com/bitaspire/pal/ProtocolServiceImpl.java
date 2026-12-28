package com.bitaspire.pal;

import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.protocol.ProtocolIdentity;
import com.bitaspire.pal.protocol.bukkit.BukkitAdapter;
import com.bitaspire.pal.protocol.bukkit.BukkitAdapters;
import com.bitaspire.pal.protocol.bukkit.BukkitOptions;
import me.croabeast.file.ConfigurableFile;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CompletionStage;

final class ProtocolServiceImpl extends AbstractService {

    private BukkitAdapter adapter;
    private BukkitOptions options = BukkitOptions.defaults();
    private final Listener uniqueIdListener = new PremiumUniqueIdListener(plugin(), this);

    ProtocolServiceImpl(@NotNull PALApi api) {
        super(api);
    }

    @Override
    public boolean register() {
        super.register();
        reload();
        Bukkit.getPluginManager().registerEvents(uniqueIdListener, plugin());

        if (isChallenging() && !PremiumUniqueIdListener.isSupported()
                && api.getPremiumService().options().isUsePremiumUuid()) {
            plugin().getLogger().warning("This server cannot change the login UUID (Paper's profile API is missing), "
                    + "so premium players keep their offline UUID. use-premium-uuid needs Paper or Folia.");
        }
        return true;
    }

    void reload() {
        if (adapter != null) adapter.stop();
        options = load(plugin());
        adapter = BukkitAdapters.create(plugin(), options, this::storedAccount);
        adapter.start();
        warnIfUnsupported();
    }

    boolean isChallenging() {
        return adapter != null && adapter.isChallenging();
    }

    void challenge(@NotNull String name) {
        if (adapter != null) adapter.challenge(name);
    }

    @Nullable
    ProtocolIdentity consumeVerified(@NotNull String name) {
        return adapter == null ? null : adapter.consumeVerified(name);
    }

    @Nullable
    ProtocolIdentity findVerified(@NotNull String name) {
        return adapter == null ? null : adapter.findVerified(name);
    }

    @NotNull
    private CompletionStage<BukkitAdapter.StoredAccount> storedAccount(@NotNull String name) {
        return api.getAccountService().findByName(name).thenApply(account -> {
            if (!account.isPresent()) return BukkitAdapter.StoredAccount.NONE;
            return account.get().getType() == PALAccount.Type.PREMIUM
                    ? BukkitAdapter.StoredAccount.PREMIUM
                    : BukkitAdapter.StoredAccount.OFFLINE;
        });
    }

    @Override
    public boolean unregister() {
        HandlerList.unregisterAll(uniqueIdListener);
        if (adapter != null) adapter.stop();
        adapter = null;
        return super.unregister();
    }

    boolean supportsLoginPhase() {
        return adapter != null && adapter.supportsLoginPhase();
    }

    private void warnIfUnsupported() {
        if (!options.isEnabled() || supportsLoginPhase()) return;
        if (plugin().getServer().getOnlineMode()) return;

        plugin().getLogger().warning("PAL Protocol Bukkit cannot prove premium ownership on standalone offline-mode Bukkit.");
        plugin().getLogger().warning("Use proxy PAL Native, FastLogin, or online-mode for automatic premium login proof.");
    }

    @NotNull
    private static BukkitOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "premium");
            file.saveDefaults();

            return BukkitOptions.builder()
                    .enabled(ConfigValues.bool(file, "premium.protocol.enabled", true)
                            && ConfigValues.bool(file, "premium.enabled", true)
                            && ConfigValues.bool(file, "premium.pal-resolver.enabled", true)
                            && IdentityMode.from(ConfigValues.string(file, "premium.mode", "HYBRID")) != IdentityMode.OFFLINE_ONLY)
                    .requireLoginPhase(ConfigValues.bool(file, "premium.protocol.phase-required", true))
                    .timeoutMillis(ConfigValues.integer(file, "premium.protocol.timeout-ms", 5000))
                    .premiumNameLookup(ConfigValues.bool(file, "premium.premium-accounts.protect-premium-name-from-offline", true)
                            && !"ALLOW".equalsIgnoreCase(ConfigValues.string(file, "premium.offline-accounts.block-if-premium-name-exists", "ASK")))
                    .crackedRetry("ASK".equalsIgnoreCase(ConfigValues.string(file, "premium.offline-accounts.block-if-premium-name-exists", "ASK")))
                    .mode(mode(ConfigValues.string(file, "premium.protocol.mode", "AUTO")))
                    .build();
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not load premium protocol options: " + exception.getMessage());
            return BukkitOptions.defaults();
        }
    }

    @NotNull
    private static BukkitOptions.Mode mode(@NotNull String value) {
        try {
            return BukkitOptions.Mode.valueOf(value.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException ignored) {
            return BukkitOptions.Mode.AUTO;
        }
    }




    @NotNull
    private PALPlugin plugin() {
        return (PALPlugin) api;
    }
}
