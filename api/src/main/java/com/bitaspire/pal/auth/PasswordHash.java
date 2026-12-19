package com.bitaspire.pal.auth;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

@Getter
@AllArgsConstructor
public final class PasswordHash {

    @NotNull
    private final String algorithm;

    @NotNull
    private final String encoded;

    private final int version;
}
