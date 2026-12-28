package com.bitaspire.pal.mod.forwarding;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyForwardingTest {

    // Built from a char, not a "\0" string literal: "\0" followed by a digit is a lexer
    // trap (\0203 reads as the three-digit octal escape \020, not NUL then "203").
    private static final String NUL = String.valueOf((char) 0);

    @Test
    void parsesABungeeCordStyleHost() throws Exception {
        UUID uniqueId = UUID.randomUUID();
        String host = "play.example.com" + NUL + "203.0.113.9" + NUL + uniqueId + NUL + "[]";

        Optional<ForwardedIdentity> identity = LegacyForwarding.parse(host);

        assertTrue(identity.isPresent());
        assertEquals(InetAddress.getByName("203.0.113.9"), identity.get().getAddress());
        assertEquals(uniqueId, identity.get().getUniqueId());
        assertFalse(identity.get().isOnlineMode());
    }

    /** The format BungeeCord and Velocity's legacy mode really send. */
    @Test
    void parsesAnUndashedUuid() {
        UUID uniqueId = UUID.randomUUID();
        String host = "play.example.com" + NUL + "203.0.113.9" + NUL
                + uniqueId.toString().replace("-", "") + NUL + "[]";

        assertEquals(uniqueId, LegacyForwarding.parse(host).get().getUniqueId());
    }

    @Test
    void parsesWithoutAPropertiesSegment() {
        String host = "play.example.com" + NUL + "203.0.113.9" + NUL + UUID.randomUUID();

        assertTrue(LegacyForwarding.parse(host).isPresent());
    }

    @Test
    void rejectsAPlainHostWithNoForwarding() {
        assertFalse(LegacyForwarding.parse("play.example.com").isPresent());
    }

    @Test
    void rejectsANullHost() {
        assertFalse(LegacyForwarding.parse(null).isPresent());
    }

    @Test
    void rejectsAMalformedUuid() {
        String host = "play.example.com" + NUL + "203.0.113.9" + NUL + "not-a-uuid" + NUL + "[]";

        assertFalse(LegacyForwarding.parse(host).isPresent());
    }

    @Test
    void rejectsAMalformedAddress() {
        String host = "play.example.com" + NUL + "not an address" + NUL + UUID.randomUUID();

        assertFalse(LegacyForwarding.parse(host).isPresent());
    }
}
