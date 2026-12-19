package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Data only. Each platform loads it its own way: on Bukkit that is
 * {@code AuthOptionsLoader}, reading security.yml.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class AuthOptions {

    private final boolean registration;
    private final boolean repeat;
    private final int minLength;
    private final int maxLength;
    private final boolean blockUsername;
    private final boolean rehash;
    private final Pattern namePattern;

    private final boolean changeInvalidates;

    private final boolean bruteForce;
    private final int maxAttempts;
    private final int windowSeconds;
    private final int lockoutSeconds;
    private final long ipThrottleMillis;
    private final long usernameThrottleMillis;

    @NotNull
    private final Set<String> commonPasswords;

    public boolean isCommon(@NotNull String password) {
        return commonPasswords.contains(password.toLowerCase());
    }

    @NotNull
    static AuthOptions defaults() {
        return new AuthOptions(true, true, 6, 64, true, true,
                Pattern.compile("^[A-Za-z0-9_]{3,16}$"),
                true,
                true, 5, 300, 300, 750, 750,
                commonPasswords());
    }

    @NotNull
    static Set<String> commonPasswords() {
        return new HashSet<>(Arrays.asList(
                "password", "password1", "123456", "12345678", "123456789",
                "qwerty", "abc123", "minecraft", "letmein", "admin"
        ));
    }
}
