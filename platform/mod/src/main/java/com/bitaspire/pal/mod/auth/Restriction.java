package com.bitaspire.pal.mod.auth;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * What a realm can take away from a player who has not authenticated yet.
 *
 * <p>Each constant carries the message shown when it fires, so a loader only has to name
 * the action it intercepted.
 */
@Getter
@RequiredArgsConstructor
public enum Restriction {

    MOVEMENT("pre-auth.move"),
    CHAT("pre-auth.chat"),
    COMMANDS("pre-auth.command"),
    INVENTORY("pre-auth.inventory"),
    ITEM_DROP("pre-auth.item"),
    ITEM_PICKUP("pre-auth.item"),
    BLOCK_PLACE("pre-auth.block"),
    BLOCK_BREAK("pre-auth.block"),
    DAMAGE("pre-auth.damage"),
    INTERACT("pre-auth.interact");

    @NotNull
    private final String message;

    /** The properties key this restriction is read from, under a realm's section. */
    @NotNull
    public String getKey() {
        return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
}
