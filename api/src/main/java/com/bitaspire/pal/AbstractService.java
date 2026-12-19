package com.bitaspire.pal;

import com.bitaspire.pal.storage.StorageService;
import org.jetbrains.annotations.ApiStatus;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
@ApiStatus.Internal
public abstract class AbstractService {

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

    @NotNull
    protected StorageService storage() {
        return api.getStorageService();
    }
}
