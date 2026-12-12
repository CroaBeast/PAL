package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
abstract class AbstractService {

    @NotNull
    protected final PALApi api;
    @Getter
    private boolean registered = false;

    public boolean register() {
        registered = true;
        return true;
    }

    public boolean unregister() {
        registered = false;
        return true;
    }
}
