package com.bitaspire.pal.event;

import lombok.Getter;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Fired off the main thread, before the player's data loads, when PAL copied vanilla data
 * from the offline UUID to the premium UUID. Plugins keyed by UUID can move their own data here.
 */
@Getter
public final class PALUniqueIdMigrateEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    @NotNull
    private final String name;
    @NotNull
    private final UUID offlineUniqueId;
    @NotNull
    private final UUID premiumUniqueId;

    public PALUniqueIdMigrateEvent(@NotNull String name, @NotNull UUID offlineUniqueId, @NotNull UUID premiumUniqueId) {
        super(true);
        this.name = name;
        this.offlineUniqueId = offlineUniqueId;
        this.premiumUniqueId = premiumUniqueId;
    }

    @NotNull
    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
