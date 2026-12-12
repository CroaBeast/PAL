package com.bitaspire.pal.mod.login;

import lombok.Getter;
import org.jetbrains.annotations.NotNull;

public final class ModProtocolOptions {

    private final boolean enabled;
    @Getter @NotNull private final Mode mode;
    @Getter private final boolean requireLoginPhase;
    @Getter private final int timeoutMillis;

    public ModProtocolOptions(boolean enabled, @NotNull Mode mode, boolean requireLoginPhase, int timeoutMillis) {
        this.enabled = enabled;
        this.mode = mode;
        this.requireLoginPhase = requireLoginPhase;
        this.timeoutMillis = Math.max(0, timeoutMillis);
    }

    public boolean isEnabled() {
        return enabled && mode != Mode.DISABLED;
    }

    public enum Mode {
        AUTO,
        PAL_NATIVE,
        DISABLED;

        @NotNull
        public static Mode from(String value) {
            if (value == null) return AUTO;

            try {
                return valueOf(value.trim().toUpperCase().replace('-', '_'));
            } catch (IllegalArgumentException ignored) {
                return AUTO;
            }
        }
    }
}
