package com.bitaspire.pal.auth;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

import java.security.SecureRandom;

/**
 * The password PAL gives an account it registered on the player's behalf, because Mojang
 * vouched for the connection rather than because anyone typed anything.
 *
 * <p>It exists so the account is still theirs when premium verification is not available:
 * Mojang down, the proxy gone, or the same name arriving from a client that cannot do the
 * handshake. Without it a premium account has no second way in at all.
 */
@UtilityClass
public class PasswordGenerator {

    /**
     * No 0/O, 1/l/I, and nothing a chat client renders ambiguously. The player reads this
     * off the screen once and may copy it by hand, so the alphabet is chosen to survive
     * that rather than to squeeze entropy into each character; length carries that part.
     */
    private final char[] ALPHABET =
            "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789#$%+=?@".toCharArray();

    private final SecureRandom RANDOM = new SecureRandom();

    /**
     * @param length  what the server asked for, clamped into what the password policy
     *                accepts so a generated password can never fail the validation a typed
     *                one goes through
     * @param minimum {@code auth.password.min-length}
     * @param maximum {@code auth.password.max-length}
     */
    @NotNull
    public String generate(int length, int minimum, int maximum) {
        int bounded = Math.max(minimum, Math.min(length, maximum));
        if (bounded < 1) bounded = 1;

        StringBuilder builder = new StringBuilder(bounded);
        for (int index = 0; index < bounded; index++) {
            builder.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }

        return builder.toString();
    }
}
