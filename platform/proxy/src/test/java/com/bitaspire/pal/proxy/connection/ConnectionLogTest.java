package com.bitaspire.pal.proxy.connection;

import com.bitaspire.pal.identity.IdentityTrust;
import com.bitaspire.pal.identity.IdentityType;
import com.bitaspire.pal.proxy.session.AuthSession;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionLogTest {

    private static final ConnectionRequest REQUEST = ConnectionRequest.of(
            "CroaBeast",
            UUID.fromString("5843a491-fdbc-440a-a54f-c6c2bac73c58"),
            new InetSocketAddress("203.0.113.7", 25565)
    );

    @Test
    void reportsDeniedConnectionsAsFailures() {
        ConnectionDecision decision = ConnectionDecision.deny("You must authenticate");

        assertEquals("CroaBeast (203.0.113.7) was denied: You must authenticate.",
                ConnectionLog.line(REQUEST, decision, true));
        assertTrue(ConnectionLog.isFailure(decision));
    }

    @Test
    void namesTheServerAnUnauthenticatedPlayerIsSentTo() {
        ConnectionDecision decision = ConnectionDecision.redirect("auth", "Log in first");

        assertEquals("CroaBeast (203.0.113.7) is not authenticated, sending to 'auth'.",
                ConnectionLog.line(REQUEST, decision, false));
        assertFalse(ConnectionLog.isFailure(decision));
    }

    @Test
    void tellsPremiumAutoLoginApartFromAPasswordSession() {
        ConnectionDecision decision = ConnectionDecision
                .allow(session(IdentityType.JAVA_PREMIUM, "MOJANG"))
                .outcome(ConnectionDecision.Outcome.AUTO_LOGIN);

        assertEquals("CroaBeast (203.0.113.7) was auto-logged in as JAVA_PREMIUM by MOJANG.",
                ConnectionLog.line(REQUEST, decision, true));
    }

    /** Server switches would otherwise repeat the same line for every hop. */
    @Test
    void logsResumedSessionsOnlyOnTheConnectionItself() {
        ConnectionDecision decision = ConnectionDecision.allow(session(IdentityType.UNKNOWN, null));

        assertEquals("CroaBeast (203.0.113.7) resumed an authenticated session.",
                ConnectionLog.line(REQUEST, decision, true));
        assertNull(ConnectionLog.line(REQUEST, decision, false));
    }

    @Test
    void staysQuietWhenThereIsNothingToReport() {
        assertNull(ConnectionLog.line(REQUEST, ConnectionDecision.allow(), true));
    }

    private static AuthSession session(IdentityType type, String source) {
        return AuthSession.builder()
                .uniqueId(UUID.randomUUID())
                .name("CroaBeast")
                .sessionId("session")
                .identityType(type)
                .identityTrust(IdentityTrust.UNVERIFIED)
                .verifiedIdentity(true)
                .authenticatedAtMillis(System.currentTimeMillis())
                .expiresAtMillis(System.currentTimeMillis() + 60_000L)
                .source(source)
                .build();
    }
}
