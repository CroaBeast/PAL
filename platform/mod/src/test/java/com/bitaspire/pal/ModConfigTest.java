package com.bitaspire.pal;

import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.mod.auth.PreAuthOptions;
import com.bitaspire.pal.mod.auth.Restriction;
import com.bitaspire.pal.mod.login.ModProtocolOptions;
import com.bitaspire.pal.storage.StorageType;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.Realm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModConfigTest {

    private static final Logger LOGGER = Logger.getLogger("ModConfigTest");
    private static final String[] SPLIT_FILES = {
            "config.properties",
            "storage.properties",
            "bridge.properties",
            "security.properties",
            "premium.properties",
            "pre-auth.properties"
    };

    private static ModConfig load(Path folder, String contents) throws IOException {
        if (contents != null)
            Files.write(folder.resolve("pal.properties"), contents.getBytes(StandardCharsets.UTF_8));
        return ModConfig.load(folder.toFile(), LOGGER);
    }

    @Test
    void writesADefaultFileOnFirstRun(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, null);

        for (String file : SPLIT_FILES)
            assertTrue(Files.exists(folder.resolve(file)), file);
        assertEquals(StorageType.SQLITE, config.storage(folder.toFile()).getType());
        assertEquals("change-me", config.bridge().getSecret());
    }

    /**
     * The whole point of the file. On defaults the secret stays unusable, so a modded
     * backend signs nothing and never announces itself to a proxy.
     */
    @Test
    void aConfiguredSecretIsWhatMakesTheHelloSendable(@TempDir Path folder) throws IOException {
        ModConfig untouched = load(folder, null);
        assertEquals(0, HelloMessage.encode(Platform.FABRIC, "0.2.0", untouched.bridge().getSecret()).length);

        Files.write(folder.resolve("bridge.properties"), "bridge.secret=a-real-secret\n".getBytes(StandardCharsets.UTF_8));
        ModConfig configured = ModConfig.load(folder.toFile(), LOGGER);
        byte[] payload = HelloMessage.encode(Platform.FABRIC, "0.2.0", configured.bridge().getSecret());

        assertTrue(payload.length > 0);
        assertTrue(HelloMessage.decode(payload, "a-real-secret", 30).isPresent());
    }

    @Test
    void readsLegacyPalPropertiesAsFallback(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, "bridge.secret=legacy-secret\nstorage.type=MYSQL\n");

        assertEquals("legacy-secret", config.bridge().getSecret());
        assertEquals(StorageType.MYSQL, config.storage(folder.toFile()).getType());
    }

    @Test
    void splitFilesOverrideLegacyPalProperties(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("pal.properties"), "bridge.secret=legacy-secret\n".getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("bridge.properties"), "bridge.secret=split-secret\n".getBytes(StandardCharsets.UTF_8));

        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);

        assertEquals("split-secret", config.bridge().getSecret());
    }

    @Test
    void readsStorageAndBridgeValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("storage.properties"), (
                "storage.type=MYSQL\n"
                + "storage.table-prefix=srv1_\n"
                + "storage.host=db.internal\n"
                + "storage.port=3307\n"
                + "storage.ssl=false\n").getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("bridge.properties"), (
                "bridge.enabled=true\n"
                + "bridge.mode=REDIS\n"
                + "bridge.proxy-addresses=10.0.0.1, 10.0.0.2\n").getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);

        StorageSettings storage = config.storage(folder.toFile());
        assertEquals(StorageType.MYSQL, storage.getType());
        assertEquals("srv1_", storage.getTablePrefix());
        assertEquals("db.internal", storage.getHost());
        assertEquals(3307, storage.getPort());
        assertEquals(false, storage.isSsl());

        BridgeOptions bridge = config.bridge();
        assertTrue(bridge.isEnabled());
        assertEquals(BridgeService.Mode.REDIS, bridge.getMode());
        assertEquals(2, bridge.getProxyAddresses().size());
        assertTrue(bridge.getProxyAddresses().contains("10.0.0.2"));
    }

    @Test
    void keepsDefaultsForJunkValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("storage.properties"), (
                "storage.port=not-a-number\n"
                + "storage.ssl=maybe\n"
                + "storage.table-prefix=\n").getBytes(StandardCharsets.UTF_8));
        Files.write(folder.resolve("bridge.properties"), "bridge.servers=\n".getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);

        assertEquals(true, config.storage(folder.toFile()).isSsl());
        assertEquals("pal_", config.storage(folder.toFile()).getTablePrefix());
        assertEquals(1, config.bridge().getServers());
    }

    @Test
    void sanitizesTheTablePrefix(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("storage.properties"), "storage.table-prefix=drop;table \n".getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);
        assertEquals("drop_table", config.storage(folder.toFile()).getTablePrefix());
    }

    @Test
    void keepsTheSqliteFileInsideTheDataFolder(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("storage.properties"), "storage.sqlite-file=accounts.db\n".getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);
        File sqlite = config.storage(folder.toFile()).getSqliteFile();

        assertEquals("accounts.db", sqlite.getName());
        assertEquals(folder.toFile(), sqlite.getParentFile());
    }

    @Test
    void readsAuthAndSessionDefaults(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, null);

        AuthOptions auth = config.auth();
        assertTrue(auth.isRegistration());
        assertEquals(6, auth.getMinLength());
        assertEquals(64, auth.getMaxLength());
        assertTrue(auth.isBruteForce());
        assertEquals(5, auth.getMaxAttempts());
        assertEquals(750L, auth.getIpThrottleMillis());
        assertTrue(auth.getNamePattern().matcher("Steve").matches());
        assertEquals(false, auth.getNamePattern().matcher("a b").matches());

        SessionOptions session = config.session();
        assertTrue(session.isEnabled());
        assertEquals(30, session.getMinutes());
        assertTrue(session.isBindIp());
        assertTrue(session.isBindName());
    }

    @Test
    void readsConfiguredAuthAndSessionValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("security.properties"), (
                "auth.registration.enabled=false\n"
                + "auth.passwords.min-length=10\n"
                + "auth.brute-force.ip-throttle-ms=1500\n"
                + "auth.sessions.duration-minutes=120\n"
                + "auth.sessions.bind-ip=false\n").getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);

        assertEquals(false, config.auth().isRegistration());
        assertEquals(10, config.auth().getMinLength());
        assertEquals(1500L, config.auth().getIpThrottleMillis());
        assertEquals(120, config.session().getMinutes());
        assertEquals(false, config.session().isBindIp());
    }

    @Test
    void readsTwoFactorDefaults(@TempDir Path folder) throws IOException {
        TwoFactorOptions twoFactor = load(folder, null).twoFactor();

        // Off by default: turning it on locks anyone who enables it to their app.
        assertEquals(false, twoFactor.isEnabled());
        assertTrue(twoFactor.isTotp());
        assertTrue(twoFactor.isBackupCodes());
        assertEquals(6, twoFactor.getDigits());
        assertEquals(30, twoFactor.getPeriodSeconds());
        assertEquals(8, twoFactor.getBackupCodeAmount());
        assertEquals("PAL", twoFactor.getIssuer());
    }

    @Test
    void readsConfiguredTwoFactorValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("security.properties"), (
                "auth.two-factor.enabled=true\n"
                + "auth.two-factor.digits=8\n"
                + "auth.two-factor.backup-code-amount=12\n").getBytes(StandardCharsets.UTF_8));
        TwoFactorOptions twoFactor = ModConfig.load(folder.toFile(), LOGGER).twoFactor();

        assertTrue(twoFactor.isEnabled());
        assertEquals(8, twoFactor.getDigits());
        assertEquals(12, twoFactor.getBackupCodeAmount());
    }

    @Test
    void readsConfiguredPreAuthValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("pre-auth.properties"), (
                "pre-auth.timeout-seconds=45\n"
                + "pre-auth.kick-on-timeout=false\n"
                + "pre-auth.default-realm=LIMBO\n"
                + "pre-auth.auth.restrict.movement=false\n"
                + "pre-auth.auth.restrict.chat=true\n"
                + "pre-auth.auth.allowed-commands=login, /minecraft:register secret, 2fa\n"
                + "pre-auth.auth.spawn.enabled=true\n"
                + "pre-auth.auth.spawn.world=minecraft:overworld\n"
                + "pre-auth.auth.spawn.x=12.5\n"
                + "pre-auth.auth.spawn.y=70\n"
                + "pre-auth.auth.spawn.z=-4\n"
                + "pre-auth.auth.spawn.yaw=90\n"
                + "pre-auth.auth.spawn.pitch=15\n"
                + "pre-auth.auth.effects=blindness;1,minecraft:slowness;3\n").getBytes(StandardCharsets.UTF_8));

        PreAuthOptions preAuth = ModConfig.load(folder.toFile(), LOGGER).preAuth();

        assertEquals(45, preAuth.getTimeoutSeconds());
        assertFalse(preAuth.isKickOnTimeout());
        assertEquals(Realm.LIMBO, preAuth.getDefaultRealm());
        assertFalse(preAuth.realm(Realm.AUTH).restricts(Restriction.MOVEMENT));
        assertTrue(preAuth.realm(Realm.AUTH).restricts(Restriction.CHAT));
        assertTrue(preAuth.realm(Realm.AUTH).allows("/login password"));
        assertTrue(preAuth.realm(Realm.AUTH).allows("/minecraft:register pass pass"));
        assertTrue(preAuth.realm(Realm.AUTH).getSpawn().isEnabled());
        assertEquals("minecraft:overworld", preAuth.realm(Realm.AUTH).getSpawn().getWorld());
        assertEquals(12.5D, preAuth.realm(Realm.AUTH).getSpawn().getX());
        assertEquals(70.0D, preAuth.realm(Realm.AUTH).getSpawn().getY());
        assertEquals(-4.0D, preAuth.realm(Realm.AUTH).getSpawn().getZ());
        assertEquals(90.0F, preAuth.realm(Realm.AUTH).getSpawn().getYaw());
        assertEquals(15.0F, preAuth.realm(Realm.AUTH).getSpawn().getPitch());
        assertEquals(2, preAuth.realm(Realm.AUTH).getEffects().size());
        assertTrue(preAuth.getManagedEffects().contains("minecraft:blindness"));
        assertTrue(preAuth.getManagedEffects().contains("minecraft:slowness"));
    }

    /** A broken regex must not take the server down with it. */
    @Test
    void fallsBackOnAnInvalidNamePattern(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("security.properties"), "auth.registration.allowed-name-pattern=[unclosed\n".getBytes(StandardCharsets.UTF_8));
        ModConfig config = ModConfig.load(folder.toFile(), LOGGER);
        assertTrue(config.auth().getNamePattern().matcher("Steve").matches());
    }

    @Test
    void readsModPremiumDefaults(@TempDir Path folder) throws IOException {
        PremiumOptions premium = load(folder, null).premium();

        assertTrue(premium.isEnabled());
        assertEquals(IdentityMode.HYBRID, premium.getMode());
        assertEquals(false, premium.isFastLoginEnabled());
        assertEquals(false, premium.isFloodgateEnabled());
        assertTrue(premium.isNativeResolverEnabled());
        assertTrue(premium.isPremiumAutoLogin());
        assertEquals("ASK", premium.getPremiumNameConflictPolicy());

        ModProtocolOptions protocol = load(folder, null).protocol();
        assertTrue(protocol.isEnabled());
        assertEquals(ModProtocolOptions.Mode.PAL_NATIVE, protocol.getMode());
        assertTrue(protocol.isRequireLoginPhase());
        assertEquals(5000, protocol.getTimeoutMillis());
    }

    @Test
    void readsConfiguredPremiumValues(@TempDir Path folder) throws IOException {
        Files.write(folder.resolve("premium.properties"), (
                "premium.enabled=false\n"
                + "premium.mode=PREMIUM_ONLY\n"
                + "premium.pal-resolver.timeout-ms=2500\n"
                + "premium.protocol.enabled=false\n"
                + "premium.protocol.mode=DISABLED\n"
                + "premium.premium-accounts.auto-login=false\n"
                + "premium.offline-accounts.block-if-premium-name-exists=BLOCK\n").getBytes(StandardCharsets.UTF_8));
        PremiumOptions premium = ModConfig.load(folder.toFile(), LOGGER).premium();

        assertEquals(false, premium.isEnabled());
        assertEquals(IdentityMode.PREMIUM_ONLY, premium.getMode());
        assertEquals(2500, premium.getNativeTimeoutMillis());
        assertEquals(false, premium.isPremiumAutoLogin());
        assertEquals("BLOCK", premium.getPremiumNameConflictPolicy());

        Files.write(folder.resolve("premium.properties"), (
                "premium.protocol.enabled=false\n"
                + "premium.protocol.mode=DISABLED\n"
                + "premium.protocol.timeout-ms=2500\n").getBytes(StandardCharsets.UTF_8));
        ModProtocolOptions protocol = ModConfig.load(folder.toFile(), LOGGER).protocol();

        assertEquals(false, protocol.isEnabled());
        assertEquals(ModProtocolOptions.Mode.DISABLED, protocol.getMode());
        assertEquals(2500, protocol.getTimeoutMillis());
    }
}
