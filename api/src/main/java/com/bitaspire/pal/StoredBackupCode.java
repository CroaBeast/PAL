package com.bitaspire.pal;

import org.jetbrains.annotations.ApiStatus;
import com.bitaspire.pal.auth.PasswordHash;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

@Getter
@AllArgsConstructor
@ApiStatus.Internal
public final class StoredBackupCode {

    private final long id;

    @NotNull
    private final PasswordHash hash;
}
