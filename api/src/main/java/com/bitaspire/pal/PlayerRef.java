package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.util.UUID;

/** The only things the core needs from a connected player. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class PlayerRef {

    @NotNull private final UUID uniqueId;
    @NotNull private final String name;
    @Nullable private final InetAddress address;
}
