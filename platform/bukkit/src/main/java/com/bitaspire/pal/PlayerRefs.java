package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** Adapts a Bukkit Player to the platform-neutral {@link PlayerRef} used by the core. */
@UtilityClass
class PlayerRefs {

    @NotNull
    PlayerRef of(@NotNull PALPlugin plugin, @NotNull Player player) {
        return new PlayerRef(player.getUniqueId(), player.getName(),
                plugin.getPreAuthService().address(player));
    }
}
