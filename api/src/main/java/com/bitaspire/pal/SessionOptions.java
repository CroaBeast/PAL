package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/** Data only. On Bukkit it is loaded by {@code SessionOptionsLoader} from security.yml. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class SessionOptions {

    private final boolean enabled;
    private final int minutes;
    private final boolean bindIp;
    private final boolean bindName;

    @NotNull
    public static SessionOptions defaults() {
        return new SessionOptions(true, 30, true, true);
    }
}
