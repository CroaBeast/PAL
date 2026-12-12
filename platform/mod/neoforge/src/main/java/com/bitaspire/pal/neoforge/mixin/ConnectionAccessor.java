package com.bitaspire.pal.neoforge.mixin;

import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches the player's connection to read their IP: {@code connection} is private with no
 * getter. NeoForge starts at 1.20.2, which is exactly the release that moved the field up
 * to ServerCommonPacketListenerImpl, so unlike the Forge tree there is no older target.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public interface ConnectionAccessor {

    @Accessor("connection")
    Connection pal$getConnection();
}
