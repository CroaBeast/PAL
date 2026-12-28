package com.bitaspire.pal;

import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.mod.PropertiesFile;
import com.bitaspire.pal.mod.auth.PreAuthOptions;
import com.bitaspire.pal.mod.forwarding.ForwardingMode;
import com.bitaspire.pal.mod.forwarding.ForwardingOptions;
import com.bitaspire.pal.mod.login.ModProtocolOptions;
import com.bitaspire.pal.storage.StorageType;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Split {@code *.properties} files for modded servers, shipped in {@code resources/pal/}
 * and copied into the data folder on first start. See {@link PropertiesFile} for why they
 * are properties and not YAML.
 *
 * <p>Until this existed every option came from {@code defaults()}, which left the bridge
 * secret at {@code change-me}. That value is rejected as unusable, so a modded backend
 * could not sign anything and never announced itself to a proxy.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class ModConfig {

    private static final String LEGACY_FILE_NAME = "pal.properties";
    private static final String[] FILE_NAMES = {
            "config.properties",
            "storage.properties",
            "bridge.properties",
            "security.properties",
            "premium.properties",
            "pre-auth.properties"
    };
    private static final String NAME_PATTERN = "^[A-Za-z0-9_]{3,16}$";

    @NotNull private final Properties properties;
    @NotNull private final Logger logger;

    @NotNull
    static ModConfig load(@NotNull File dataFolder, @NotNull Logger logger) {
        boolean fresh = true;
        if (new File(dataFolder, LEGACY_FILE_NAME).exists()) fresh = false;
        for (String fileName : FILE_NAMES) {
            if (new File(dataFolder, fileName).exists()) {
                fresh = false;
                break;
            }
        }

        ModConfig config = new ModConfig(PropertiesFile.loadLayered(dataFolder, LEGACY_FILE_NAME, FILE_NAMES, logger), logger);

        if (fresh) logger.info("Set bridge.secret in bridge.properties to use PAL behind a proxy.");
        return config;
    }

    @NotNull
    StorageSettings storage(@NotNull File dataFolder) {
        StorageType type = StorageType.from(string("storage.type", "SQLITE"));

        return new StorageSettings(
                type,
                StorageSettings.sanitizePrefix(string("storage.table-prefix", "pal_")),
                new File(dataFolder, string("storage.sqlite-file", "database.db")),
                string("storage.host", "localhost"),
                integer("storage.port", StorageSettings.defaultPort(type)),
                string("storage.database", "pal"),
                string("storage.username", "username"),
                string("storage.password", "password"),
                bool("storage.ssl", true));
    }

    int roleSkewSeconds() {
        return integer("bridge.role-skew-seconds", 30);
    }

    /**
     * Console and message formatting. The defaults differ from Bukkit's on purpose: a mod
     * loader console has no colour codes and no placeholder engine behind it, so the
     * shipped values are the plain ones the loaders were hardcoded to before.
     */
    @NotNull
    Configuration configuration() {
        return new ModConfiguration(
                bool("options.update-check", false),
                bool("options.console.colored", false),
                bool("options.console.show-message-type", true),
                bool("options.permissions.override-op", false),
                string("messages.prefix-key", "prefix"),
                raw("messages.prefix", "[PAL] "),
                string("messages.center-prefix", "<center>"),
                raw("messages.line-separator", "\n"));
    }

    @NotNull
    AuthOptions auth() {
        return new AuthOptions(
                bool("auth.registration.enabled", true),
                bool("auth.passwords.require-repeat-on-register", true),
                integer("auth.passwords.min-length", 6),
                integer("auth.passwords.max-length", 64),
                bool("auth.passwords.block-username", true),
                bool("auth.passwords.rehash-on-login", true),
                namePattern(),
                bool("auth.sessions.invalidate-on-password-change", true),
                bool("auth.brute-force.enabled", true),
                integer("auth.login.max-attempts", 5),
                integer("auth.brute-force.window-seconds", 300),
                integer("auth.brute-force.lockout-seconds", 300),
                integer("auth.brute-force.ip-throttle-ms", 750),
                integer("auth.brute-force.username-throttle-ms", 750),
                AuthOptions.commonPasswords());
    }

    @NotNull
    TwoFactorOptions twoFactor() {
        return new TwoFactorOptions(
                bool("auth.two-factor.enabled", false),
                bool("auth.two-factor.totp", true),
                bool("auth.two-factor.backup-codes", true),
                // Mod loaders have no permission nodes, so nothing reads this one; it is
                // here so the file matches the Bukkit security.yml key for key.
                string("auth.two-factor.required-permission", "pal.security.2fa.required"),
                string("auth.two-factor.issuer", "PAL"),
                integer("auth.two-factor.digits", 6),
                integer("auth.two-factor.period-seconds", 30),
                integer("auth.two-factor.window", 1),
                integer("auth.two-factor.backup-code-amount", 8),
                integer("auth.two-factor.max-attempts", 5));
    }

    @NotNull
    SessionOptions session() {
        return new SessionOptions(
                bool("auth.sessions.enabled", true),
                integer("auth.sessions.duration-minutes", 30),
                bool("auth.sessions.bind-ip", true),
                bool("auth.sessions.bind-username", true));
    }

    @NotNull
    private Pattern namePattern() {
        String pattern = string("auth.registration.allowed-name-pattern", NAME_PATTERN);

        try {
            return Pattern.compile(pattern);
        } catch (PatternSyntaxException exception) {
            logger.warning("auth.registration.allowed-name-pattern is not a valid regex: " + exception.getMessage());
            return Pattern.compile(NAME_PATTERN);
        }
    }

    @NotNull
    PreAuthOptions preAuth() {
        return PreAuthOptions.load(this::string);
    }

    @NotNull
    BridgeOptions bridge() {
        return new BridgeOptions(
                bool("bridge.enabled", false),
                BridgeService.Mode.from(string("bridge.mode", "DISABLED")),
                integer("bridge.servers", 1),
                true,
                4,
                string("bridge.auth-server", "auth"),
                bool("bridge.require-secret", true),
                string("bridge.secret", "change-me"),
                string("bridge.redis-uri", "redis://localhost:6379/0"),
                string("bridge.redis-prefix", "pal:"),
                string("bridge.redis-channel", "pal:auth"),
                bool("bridge.backend-guard", false),
                set("bridge.proxy-addresses", "127.0.0.1,::1"));
    }

    @NotNull
    PremiumOptions premium() {
        return new PremiumOptions(
                bool("premium.enabled", true),
                IdentityMode.from(string("premium.mode", "HYBRID")),
                bool("premium.fast-login.enabled", false),
                bool("premium.fast-login.required", false),
                bool("premium.fast-login.auto-detect", false),
                bool("premium.pal-resolver.enabled", true),
                integer("premium.pal-resolver.cache-minutes", 1440),
                integer("premium.pal-resolver.timeout-ms", 5000),
                bool("premium.pal-resolver.trust-name-lookup", false),
                bool("premium.pal-resolver.bukkit-online-mode-proof", true),
                string("premium.pal-resolver.fallback-on-mojang-error", "OFFLINE_LOGIN"),
                bool("premium.premium-accounts.auto-login", true),
                bool("premium.premium-accounts.upgrade-offline-on-verified-login", true),
                bool("premium.premium-accounts.protect-premium-name-from-offline", true),
                PremiumOptions.DetectMode.from(string("premium.detect.mode", "LOOKUP")),
                integer("premium.detect.lookup-wait-ms", 2000),
                bool("premium.auto-register.enabled", true),
                bool("premium.auto-register.generate-password", true),
                integer("premium.auto-register.password-length", 16),
                bool("premium.auto-register.show-password", true),
                bool("premium.offline-accounts.enabled", true),
                string("premium.offline-accounts.block-if-premium-name-exists", "ASK"),
                bool("premium.bedrock.floodgate.enabled", false),
                bool("premium.bedrock.floodgate.auto-login", false),
                false, false, false);
    }

    /**
     * How this backend trusts a proxy's account of a connecting player, when the proxy is
     * a bare Velocity or BungeeCord rather than something PAL's own bridge already covers.
     */
    @NotNull
    ForwardingOptions forwarding() {
        return new ForwardingOptions(
                ForwardingMode.from(string("forwarding.mode", "NONE")),
                string("forwarding.secret", "change-me"));
    }

    @NotNull
    ModProtocolOptions protocol() {
        return new ModProtocolOptions(
                bool("premium.protocol.enabled", true),
                ModProtocolOptions.Mode.from(string("premium.protocol.mode", "PAL_NATIVE")),
                bool("premium.protocol.phase-required", true),
                integer("premium.protocol.timeout-ms", 5000));
    }

    @NotNull
    private String string(@NotNull String key, @NotNull String fallback) {
        String value = properties.getProperty(key);
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    /**
     * As {@link #string}, but keeps whatever the owner wrote. A message prefix ends in a
     * space and a line separator is nothing but whitespace, so trimming either of them
     * throws the value away.
     */
    @NotNull
    private String raw(@NotNull String key, @NotNull String fallback) {
        String value = properties.getProperty(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private int integer(@NotNull String key, int fallback) {
        try {
            return Integer.parseInt(string(key, String.valueOf(fallback)));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private boolean bool(@NotNull String key, boolean fallback) {
        String value = string(key, String.valueOf(fallback)).toLowerCase(Locale.ROOT);

        if ("true".equals(value) || "yes".equals(value)) return true;
        if ("false".equals(value) || "no".equals(value)) return false;
        return fallback;
    }

    @NotNull
    private Set<String> set(@NotNull String key, @NotNull String fallback) {
        Set<String> values = new HashSet<>();
        for (String part : string(key, fallback).split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) values.add(trimmed);
        }
        return values;
    }
}
