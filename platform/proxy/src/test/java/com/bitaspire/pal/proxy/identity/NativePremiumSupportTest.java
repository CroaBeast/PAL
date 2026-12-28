package com.bitaspire.pal.proxy.identity;

import com.bitaspire.pal.protocol.proxy.ProxyDecision;
import com.bitaspire.pal.proxy.bridge.ProxyBridgeConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativePremiumSupportTest {

    @TempDir
    Path folder;

    @Test
    void retryFromSameAddressJoinsOfflineOnce() throws IOException {
        Files.write(folder.resolve("bridge.yml"),
                "bridge:\n  native:\n    cracked-retry: true\n".getBytes(StandardCharsets.UTF_8));
        ProxyBridgeConfig config = ProxyBridgeConfig.load(folder.toFile(), 1);

        NativePremiumSupport support = new NativePremiumSupport();
        // Seeded so no Mojang lookup happens.
        support.decisions.put("steve", IdentityResolver.NativeDecision.from(
                ProxyDecision.online(UUID.randomUUID(), "Steve"), "Steve"));

        InetAddress first = InetAddress.getByName("10.0.0.1");
        InetAddress other = InetAddress.getByName("10.0.0.2");

        assertTrue(support.prepare("Steve", first, config, false).isOnlineMode());
        assertTrue(support.prepare("Steve", other, config, false).isOnlineMode());
        assertFalse(support.prepare("Steve", other, config, false).isOnlineMode());
        assertTrue(support.prepare("Steve", other, config, false).isOnlineMode());
    }
}
