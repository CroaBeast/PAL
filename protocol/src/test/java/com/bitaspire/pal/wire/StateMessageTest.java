package com.bitaspire.pal.wire;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateMessageTest {

    private static final String SECRET = "a-real-secret";

    @Test
    void roundTripsAState() {
        UUID player = UUID.randomUUID();
        byte[] payload = StateMessage.encode(player, StateMessage.State.AUTHENTICATED, SECRET);

        Optional<StateMessage> decoded = StateMessage.decode(player, payload, SECRET, 30);
        assertTrue(decoded.isPresent());
        assertEquals(StateMessage.State.AUTHENTICATED, decoded.get().getState());
    }

    /** A backend can only speak for the player whose connection the message arrived on. */
    @Test
    void refusesAMessageMeantForAnotherPlayer() {
        UUID player = UUID.randomUUID();
        byte[] payload = StateMessage.encode(player, StateMessage.State.UNAUTHENTICATED, SECRET);

        assertFalse(StateMessage.decode(UUID.randomUUID(), payload, SECRET, 30).isPresent());
    }

    @Test
    void refusesAForeignSignature() {
        UUID player = UUID.randomUUID();
        byte[] payload = StateMessage.encode(player, StateMessage.State.AUTHENTICATED, "another-secret");

        assertFalse(StateMessage.decode(player, payload, SECRET, 30).isPresent());
    }

    @Test
    void staysSilentWithoutAConfiguredSecret() {
        assertEquals(0, StateMessage.encode(UUID.randomUUID(), StateMessage.State.AUTHENTICATED, "change-me").length);
    }

    @Test
    void refusesGarbage() {
        assertFalse(StateMessage.decode(UUID.randomUUID(), "garbage".getBytes(), SECRET, 30).isPresent());
    }
}
