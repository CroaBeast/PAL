package com.bitaspire.pal.protocol.mojang;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@AllArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public final class MojangProfile {

    @NotNull
    private final UUID uniqueId;

    @NotNull
    private final String name;

    // The signed skin property of a hasJoined response, null for name lookups.
    @Nullable
    private final String textures;

    @Nullable
    private final String texturesSignature;
}
