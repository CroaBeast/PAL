package com.bitaspire.pal.fabric.net;

import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.mod.forwarding.VelocityForwarding;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.NotNull;
//? if >=1.21.11 {
/*import net.minecraft.resources.Identifier;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}
// PacketByteBufs was renamed FriendlyByteBufs after the networking-api-v1 rewrite in 26.1.
//? if >=26.1 {
/*import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
*///?} else {
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
//?}

import java.util.Optional;

/**
 * Velocity modern forwarding on Fabric, over Fabric API's login-query handshake: the same
 * request/response exchange Fabric API itself uses to negotiate mod lists during login,
 * pointed at Velocity's {@code velocity:player_info} channel instead.
 *
 * <p>Fabric API already makes the login phase wait for a response to every query it sent
 * before letting vanilla continue, so nothing here has to block manually. A proxy that
 * never answers (not Velocity, or Velocity not in modern mode) just leaves nothing in
 * {@link ForwardingRegistry}, and the connection falls back to PAL's ordinary login flow.
 */
public final class FabricForwarding {

    //? if >=1.21.11 {
    /*private static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("velocity", "player_info");
    *///?} else {
    private static final ResourceLocation CHANNEL = new ResourceLocation("velocity", "player_info");
    //?}

    private FabricForwarding() {
    }

    public static void enable(@NotNull String secret) {
        ServerLoginConnectionEvents.QUERY_START.register((handler, server, sender, synchronizer) ->
                sender.sendPacket(CHANNEL, emptyBuf()));

        ServerLoginNetworking.registerGlobalReceiver(CHANNEL,
                (server, handler, understood, buf, synchronizer, responseSender) -> {
                    if (!understood) return;

                    byte[] payload = new byte[buf.readableBytes()];
                    buf.readBytes(payload);

                    Optional<ForwardedIdentity> identity = VelocityForwarding.verify(payload, secret);
                    identity.ifPresent(value -> ForwardingRegistry.remember(value.getUsername(), value));
                });
    }

    @NotNull
    private static FriendlyByteBuf emptyBuf() {
        //? if >=26.1 {
        /*return FriendlyByteBufs.create();
        *///?} else {
        return PacketByteBufs.create();
        //?}
    }
}
