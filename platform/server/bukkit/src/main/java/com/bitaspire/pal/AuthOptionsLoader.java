package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Loads {@link AuthOptions} from security.yml. This is the Bukkit half of the old
 * AuthOptions.load: the data itself now lives in the core module.
 */
@UtilityClass
class AuthOptionsLoader {

    @NotNull
    AuthOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "security");
            file.saveDefaults();

            return new AuthOptions(
                    ConfigValues.bool(file, "auth.registration.enabled", true),
                    ConfigValues.bool(file, "auth.passwords.require-repeat-on-register", true),
                    ConfigValues.integer(file, "auth.passwords.min-length", 6),
                    ConfigValues.integer(file, "auth.passwords.max-length", 64),
                    ConfigValues.bool(file, "auth.passwords.block-username", true),
                    ConfigValues.bool(file, "auth.passwords.rehash-on-login", true),
                    Pattern.compile(ConfigValues.string(file, "auth.registration.allowed-name-pattern", "^[A-Za-z0-9_]{3,16}$")),
                    ConfigValues.bool(file, "auth.sessions.invalidate-on-password-change", true),
                    ConfigValues.bool(file, "auth.brute-force.enabled", true),
                    ConfigValues.integer(file, "auth.login.max-attempts", 5),
                    ConfigValues.integer(file, "auth.brute-force.window-seconds", 300),
                    ConfigValues.integer(file, "auth.brute-force.lockout-seconds", 300),
                    ConfigValues.integer(file, "auth.brute-force.ip-throttle-ms", 750),
                    ConfigValues.integer(file, "auth.brute-force.username-throttle-ms", 750),
                    AuthOptions.commonPasswords()
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load security.yml: " + exception.getMessage());
            return AuthOptions.defaults();
        }
    }



}
