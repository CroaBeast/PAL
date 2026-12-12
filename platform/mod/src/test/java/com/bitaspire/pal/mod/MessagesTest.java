package com.bitaspire.pal.mod;

import com.bitaspire.pal.auth.AuthResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    private final Messages messages = Messages.defaults();

    @Test
    void shipsTheDefaultsInsideTheJar() {
        assertTrue(messages.contains("auth.prompt-login"));
        assertFalse(messages.contains("nothing.defines.this"));
    }

    @Test
    void replacesThePrefixAndTheLineBreak() {
        String confirm = messages.get("auth.premium-name-confirm");

        assertFalse(confirm.contains("<P>"));
        assertFalse(confirm.contains("<n>"));
        assertTrue(confirm.contains("\n"));
        assertTrue(confirm.startsWith("§8[§bPAL§8] "));
    }

    /** A key the core names and this file defines wins over the coarse per-type message. */
    @Test
    void prefersTheMessageKeyTheCoreNamed() {
        AuthResult blocked = AuthResult.of(AuthResult.Type.BLOCKED, "auth.premium-name-protected");

        assertEquals(messages.get("auth.premium-name-protected"), messages.forResult(blocked, "auth.registered"));
    }

    /** Anything the core names that a modded server has no wording for stays generic. */
    @Test
    void fallsBackToThePerTypeMessage() {
        AuthResult weak = AuthResult.of(AuthResult.Type.PASSWORD_WEAK, "auth.password-short");

        assertEquals(messages.get("auth.weak-password"), messages.forResult(weak, "auth.registered"));
    }

    @Test
    void usesTheSuccessKeyTheCallerAskedFor() {
        assertEquals(messages.get("auth.registered"), messages.forResult(AuthResult.success(), "auth.registered"));
    }

    /** The ASK flow: the player has to be told what to do, not just refused. */
    @Test
    void namesTheConfirmationMessageForAPremiumNameConflict() {
        AuthResult asked = AuthResult.of(AuthResult.Type.CONFIRMATION_REQUIRED, "auth.premium-name-confirm");

        assertEquals(messages.get("auth.premium-name-confirm"), messages.forResult(asked, "auth.registered"));
    }
}
