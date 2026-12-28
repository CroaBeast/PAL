package com.bitaspire.pal;

import com.bitaspire.pal.identity.IdentityMode;
import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.jetbrains.annotations.NotNull;

/**
 * Loads {@link PremiumOptions} from premium.yml. The data lives in the core module.
 */
@UtilityClass
class PremiumOptionsLoader {

    @NotNull
    PremiumOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "premium");
            file.saveDefaults();

            return new PremiumOptions(
                    ConfigValues.bool(file, "premium.enabled", true),
                    IdentityMode.from(ConfigValues.string(file, "premium.mode", "HYBRID")),
                    ConfigValues.bool(file, "premium.fast-login.enabled", true),
                    ConfigValues.bool(file, "premium.fast-login.required", false),
                    ConfigValues.bool(file, "premium.fast-login.auto-detect", true),
                    ConfigValues.bool(file, "premium.pal-resolver.enabled", true),
                    ConfigValues.integer(file, "premium.pal-resolver.cache-minutes", 1440),
                    ConfigValues.integer(file, "premium.pal-resolver.timeout-ms", 5000),
                    ConfigValues.bool(file, "premium.pal-resolver.trust-name-lookup", false),
                    ConfigValues.bool(file, "premium.pal-resolver.bukkit-online-mode-proof", true),
                    ConfigValues.string(file, "premium.pal-resolver.fallback-on-mojang-error", "OFFLINE_LOGIN"),
                    ConfigValues.bool(file, "premium.premium-accounts.auto-login", true),
                    ConfigValues.bool(file, "premium.premium-accounts.upgrade-offline-on-verified-login", true),
                    ConfigValues.bool(file, "premium.premium-accounts.protect-premium-name-from-offline", true),
                    // Read for consistency with the mod loaders. Bukkit ignores it: PAL Native
                    // login picks names from the protection settings instead.
                    PremiumOptions.DetectMode.from(ConfigValues.string(file, "premium.detect.mode", "LOOKUP")),
                    ConfigValues.integer(file, "premium.detect.lookup-wait-ms", 2000),
                    ConfigValues.bool(file, "premium.auto-register.enabled", true),
                    ConfigValues.bool(file, "premium.auto-register.generate-password", true),
                    ConfigValues.integer(file, "premium.auto-register.password-length", 16),
                    ConfigValues.bool(file, "premium.auto-register.show-password", true),
                    ConfigValues.bool(file, "premium.offline-accounts.enabled", true),
                    ConfigValues.string(file, "premium.offline-accounts.block-if-premium-name-exists", "ASK"),
                    ConfigValues.bool(file, "premium.bedrock.floodgate.enabled", true),
                    ConfigValues.bool(file, "premium.bedrock.floodgate.auto-login", true),
                    ConfigValues.bool(file, "premium.bedrock.floodgate.linked-use-bedrock-auto-login", false),
                    ConfigValues.bool(file, "premium.bedrock.floodgate.trust-linked-name", false),
                    ConfigValues.bool(file, "premium.premium-accounts.use-premium-uuid", true)
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load premium.yml: " + exception.getMessage());
            return PremiumOptions.defaults();
        }
    }



}
