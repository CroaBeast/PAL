package com.bitaspire.pal.mod;

import com.bitaspire.pal.auth.AuthResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Everything PAL says to a player on a modded server, in {@code messages.properties}.
 *
 * <p>Shipped in {@code resources/pal/} and copied into the data folder on first start, the
 * same way Bukkit gets {@code messages.yml}. See {@link PropertiesFile}.
 *
 * <p>The conventions are Bukkit's too: {@code <P>} is replaced by the {@code prefix} entry,
 * {@code <n>} by a line break, {@code {name}} by whatever PAL passes for it, and {@code &}
 * colour codes are translated to the section sign the client renders. A line written
 * without {@code <P>} is sent without a prefix, which is what a kick screen wants.
 */
public final class Messages {

    private static final String FILE_NAME = "messages.properties";
    private static final String PREFIX_KEY = "<P>";
    private static final String LINE_SEPARATOR = "<n>";

    private final Properties messages;

    private Messages(@NotNull Properties messages) {
        this.messages = messages;
    }

    @NotNull
    public static Messages load(@NotNull File dataFolder, @NotNull Logger logger) {
        return new Messages(PropertiesFile.load(dataFolder, FILE_NAME, logger));
    }

    /** Defaults only. Useful before a data folder exists, and in tests. */
    @NotNull
    public static Messages defaults() {
        return new Messages(PropertiesFile.defaults(FILE_NAME, Logger.getLogger("PAL")));
    }

    /**
     * @param placeholders name and value, in pairs: {@code get("auth.error", "error", cause)}
     */
    @NotNull
    public String get(@NotNull String key, @NotNull Object... placeholders) {
        String value = messages.getProperty(key);
        if (value == null) return key;

        for (int index = 0; index + 1 < placeholders.length; index += 2) {
            value = value.replace("{" + placeholders[index] + "}", String.valueOf(placeholders[index + 1]));
        }

        return colors(value.replace(PREFIX_KEY, prefix()).replace(LINE_SEPARATOR, "\n"));
    }

    public boolean contains(@NotNull String key) {
        return messages.getProperty(key) != null;
    }

    /**
     * Every line of a reply, joined by newlines so a loader sends it as one message.
     *
     * @param error what the command failed with, when it did
     */
    @NotNull
    public String format(@Nullable ModReply reply, @Nullable Throwable error) {
        if (error != null) return get("auth.error", "error", String.valueOf(error.getMessage()));
        if (reply == null) return get("auth.not-available");

        StringBuilder text = new StringBuilder();
        for (ModReply.Line line : reply.getLines()) {
            if (text.length() > 0) text.append('\n');
            text.append(get(line.getMessageKey(), line.getPlaceholders()));
        }

        return text.length() == 0 ? get("auth.not-available") : text.toString();
    }

    /**
     * What to say about an auth result.
     *
     * <p>The core names a message key for most outcomes, and it is used whenever this file
     * defines it, so a key added to the core shows up on a modded server without every
     * loader having to learn about it. Anything else falls back to the coarse per-type
     * message, which is the set a modded server has always had.
     */
    @NotNull
    public String forResult(@NotNull AuthResult result, @NotNull String successKey) {
        if (result.getType() == AuthResult.Type.SUCCESS) return get(successKey);

        String key = result.getMessageKey();
        return get(key != null && contains(key) ? key : fallbackKey(result.getType()));
    }

    @NotNull
    private static String fallbackKey(@NotNull AuthResult.Type type) {
        switch (type) {
            case ALREADY_AUTHENTICATED: return "auth.already-authenticated";
            case NOT_REGISTERED: return "auth.not-registered";
            case ALREADY_REGISTERED: return "auth.already-registered";
            case INVALID_SECRET: return "auth.invalid-password";
            case INVALID_CONFIRMATION: return "auth.invalid-confirmation";
            case PASSWORD_WEAK: return "auth.weak-password";
            case RATE_LIMITED: return "auth.rate-limited";
            case BLOCKED:
            case CONFIRMATION_REQUIRED:
                return "auth.blocked";
            default: return "auth.not-available";
        }
    }

    @NotNull
    private String prefix() {
        String prefix = messages.getProperty("prefix");
        return prefix == null ? "" : prefix;
    }

    /**
     * Only ampersands followed by a colour or format character, so a message can still
     * contain a plain "&" without turning the rest of the line into formatting.
     */
    @NotNull
    private static String colors(@NotNull String value) {
        char[] characters = value.toCharArray();
        for (int index = 0; index + 1 < characters.length; index++) {
            if (characters[index] != '&') continue;
            if ("0123456789abcdefklmnorABCDEFKLMNOR".indexOf(characters[index + 1]) < 0) continue;

            characters[index] = '§';
        }
        return new String(characters);
    }
}
