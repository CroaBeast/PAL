package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.jetbrains.annotations.NotNull;

/** Loads {@link TwoFactorOptions} from security.yml. The data lives in core. */
@UtilityClass
class TwoFactorOptionsLoader {

    @NotNull
    TwoFactorOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "security");
            file.saveDefaults();

            return new TwoFactorOptions(
                    ConfigValues.bool(file, "auth.two-factor.enabled", false),
                    ConfigValues.bool(file, "auth.two-factor.totp", true),
                    ConfigValues.bool(file, "auth.two-factor.backup-codes", true),
                    ConfigValues.string(file, "auth.two-factor.required-permission", "pal.security.2fa.required"),
                    ConfigValues.string(file, "auth.two-factor.issuer", "PAL"),
                    ConfigValues.integer(file, "auth.two-factor.digits", 6, 1),
                    ConfigValues.integer(file, "auth.two-factor.period-seconds", 30, 1),
                    ConfigValues.integer(file, "auth.two-factor.window", 1, 1),
                    ConfigValues.integer(file, "auth.two-factor.backup-code-amount", 8, 1),
                    ConfigValues.integer(file, "auth.two-factor.max-attempts", 5, 1)
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load two-factor options: " + exception.getMessage());
            return TwoFactorOptions.defaults();
        }
    }



}
