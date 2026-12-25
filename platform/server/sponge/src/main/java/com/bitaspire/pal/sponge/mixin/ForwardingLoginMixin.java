package com.bitaspire.pal.sponge.mixin;

import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * The other half of {@link ForwardingHandshakeMixin}: moves whatever it stashed by
 * connection over to {@link ForwardingRegistry}'s by-name store, the moment a name is
 * known. A separate mixin class from {@link PremiumGateMixin} on purpose &mdash; Mixin
 * applies both to the same target method without conflict, and this one has nothing to do
 * with the premium gate's redirect.
 */
@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class ForwardingLoginMixin {

    @Shadow
    private Connection connection;

    @Inject(method = "handleHello", at = @At("HEAD"))
    private void pal$applyLegacyForwarding(ServerboundHelloPacket packet, CallbackInfo callback) {
        Optional<ForwardedIdentity> identity = ForwardingRegistry.takeByConnection(connection);
        if (!identity.isPresent()) return;

        //? if >=1.19 {
        /*ForwardingRegistry.remember(packet.name(), identity.get());
        *///?} else {
        ForwardingRegistry.remember(packet.getGameProfile().getName(), identity.get());
        //?}
    }
}
