package com.bitaspire.pal.mod.forwarding;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

@Getter
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public final class ForwardingOptions {

    @NotNull
    private final ForwardingMode mode;

    /** The proxy's {@code forwarding-secret-file} content. Only modern forwarding needs it. */
    @NotNull
    private final String secret;

    public boolean isEnabled() {
        return mode != ForwardingMode.NONE;
    }

    /** {@code change-me} is the placeholder every fresh config ships with; it signs nothing. */
    public boolean hasUsableSecret() {
        String value = secret.trim();
        return !value.isEmpty() && !"change-me".equalsIgnoreCase(value);
    }
}
