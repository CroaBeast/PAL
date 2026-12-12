package com.bitaspire.pal.fabric.mixin;

import net.minecraft.network.Connection;
//? if >=1.20.2 {
/*import net.minecraft.server.network.ServerCommonPacketListenerImpl;
*///?} else {
import net.minecraft.server.network.ServerGamePacketListenerImpl;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches the player's connection to read their IP.
 *
 * <p>Vanilla never exposes it: {@code connection} is a private field with no getter in
 * every supported version. 1.20.2 only moved it up to ServerCommonPacketListenerImpl
 * when the configuration phase was introduced, which is why the target changes there.
 */
//? if >=1.20.2 {
/*@Mixin(ServerCommonPacketListenerImpl.class)
*///?} else {
@Mixin(ServerGamePacketListenerImpl.class)
//?}
public interface ConnectionAccessor {

    @Accessor("connection")
    Connection pal$getConnection();
}
