package com.bitaspire.pal.mod;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a command has to say, before anyone decides how to say it.
 *
 * <p>The pieces of the core that back the 2FA and admin commands are package-private and
 * speak in message keys, so {@code PALModHost} translates them into this and every loader
 * renders it the same way through {@link Messages#format(ModReply)}. Nothing here is a
 * Minecraft type, which is what keeps the four loaders down to command wiring.
 */
public final class ModReply {

    private final List<Line> lines = new ArrayList<>();

    private ModReply() {
    }

    /** @param placeholders name and value, in pairs, the way {@link Messages#get} takes them */
    @NotNull
    public static ModReply of(@NotNull String messageKey, @NotNull Object... placeholders) {
        return new ModReply().and(messageKey, placeholders);
    }

    /** Another line, sent after the ones already added. */
    @NotNull
    public ModReply and(@NotNull String messageKey, @NotNull Object... placeholders) {
        lines.add(new Line(messageKey, placeholders));
        return this;
    }

    @NotNull
    public List<Line> getLines() {
        return Collections.unmodifiableList(lines);
    }

    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Line {

        @NotNull private final String messageKey;
        @NotNull private final Object[] placeholders;
    }
}
