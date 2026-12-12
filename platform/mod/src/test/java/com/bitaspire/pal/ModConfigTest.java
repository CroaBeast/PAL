package com.bitaspire.pal;

import com.bitaspire.pal.bridge.BridgeService;
import com.bitaspire.pal.identity.IdentityMode;
import com.bitaspire.pal.mod.login.ModProtocolOptions;
import com.bitaspire.pal.storage.StorageType;
import com.bitaspire.pal.wire.HelloMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModConfigTest {

    private static final Logger LOGGER = Logger.getLogger("ModConfigTest");

    private static ModConfig load(Path folder, String contents) throws IOException {
        if (contents != null)
            Files.write(folder.resolve("pal.properties"), contents.getBytes(StandardCharsets.UTF_8));
        return ModConfig.load(folder.toFile(), LOGGER);
    }

    @Test
    void writesADefaultFileOnFirstRun(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, null);

        assertTrue(Files.exists(folder.resolve("pal.properties")));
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

        ModConfig configured = load(folder, "bridge.secret=a-real-secret\n");
        byte[] payload = HelloMessage.encode(Platform.FABRIC, "0.2.0", configured.bridge().getSecret());

        assertTrue(payload.length > 0);
        assertTrue(HelloMessage.decode(payload, "a-real-secret", 30).isPresent());
    }

    @Test
    void readsStorageAndBridgeValues(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder,
                "storage.type=MYSQL\n"
                + "storage.table-prefix=srv1_\n"
                + "storage.host=db.internal\n"
                + "storage.port=3307\n"
                + "storage.ssl=false\n"
                + "bridge.enabled=true\n"
                + "bridge.mode=REDIS\n"
                + "bridge.proxy-addresses=10.0.0.1, 10.0.0.2\n");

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
        ModConfig config = load(folder,
                "storage.port=not-a-number\n"
                + "storage.ssl=maybe\n"
                + "storage.table-prefix=\n"
                + "bridge.servers=\n");

        assertEquals(true, config.storage(folder.toFile()).isSsl());
        assertEquals("pal_", config.storage(folder.toFile()).getTablePrefix());
        assertEquals(1, config.bridge().getServers());
    }

    @Test
    void sanitizesTheTablePrefix(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, "storage.table-prefix=drop;table \n");
        assertEquals("drop_table", config.storage(folder.toFile()).getTablePrefix());
    }

    @Test
    void keepsTheSqliteFileInsideTheDataFolder(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, "storage.sqlite-file=accounts.db\n");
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
        ModConfig config = load(folder,
                "auth.registration.enabled=false\n"
                + "auth.passwords.min-length=10\n"
                + "auth.brute-force.ip-throttle-ms=1500\n"
                + "auth.sessions.duration-minutes=120\n"
                + "auth.sessions.bind-ip=false\n");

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
        TwoFactorOptions twoFactor = load(folder,
                "auth.two-factor.enabled=true\n"
                + "auth.two-factor.digits=8\n"
                + "auth.two-factor.backup-code-amount=12\n").twoFactor();

        assertTrue(twoFactor.isEnabled());
        assertEquals(8, twoFactor.getDigits());
        assertEquals(12, twoFactor.getBackupCodeAmount());
    }

    /** A broken regex must not take the server down with it. */
    @Test
    void fallsBackOnAnInvalidNamePattern(@TempDir Path folder) throws IOException {
        ModConfig config = load(folder, "auth.registration.allowed-name-pattern=[unclosed\n");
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
        PremiumOptions premium = load(folder,
                "premium.enabled=false\n"
                + "premium.mode=PREMIUM_ONLY\n"
                + "premium.pal-resolver.timeout-ms=2500\n"
                + "premium.protocol.enabled=false\n"
                + "premium.protocol.mode=DISABLED\n"
                + "premium.premium-accounts.auto-login=false\n"
                + "premium.offline-accounts.block-if-premium-name-exists=BLOCK\n").premium();

        assertEquals(false, premium.isEnabled());
        assertEquals(IdentityMode.PREMIUM_ONLY, premium.getMode());
        assertEquals(2500, premium.getNativeTimeoutMillis());
        assertEquals(false, premium.isPremiumAutoLogin());
        assertEquals("BLOCK", premium.getPremiumNameConflictPolicy());

        ModProtocolOptions protocol = load(folder,
                "premium.protocol.enabled=false\n"
                + "premium.protocol.mode=DISABLED\n"
                + "premium.protocol.timeout-ms=2500\n").protocol();

        assertEquals(false, protocol.isEnabled());
        assertEquals(ModProtocolOptions.Mode.DISABLED, protocol.getMode());
        assertEquals(2500, protocol.getTimeoutMillis());
    }
}
