package com.bitaspire.pal.protocol.bukkit;

import com.bitaspire.pal.protocol.ProtocolPlatform;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

@Getter
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class DisabledBukkitAdapter implements BukkitAdapter {

    @NotNull private final Plugin plugin;
    @NotNull private final BukkitOptions options;

    @NotNull
    public ProtocolPlatform getPlatform() {
        return ProtocolPlatform.BUKKIT;
    }

    @Override
    public boolean supportsLoginPhase() {
        return false;
    }

    @Override
    public void start() {
    }

    @Override
    public void stop() {
    }
}
