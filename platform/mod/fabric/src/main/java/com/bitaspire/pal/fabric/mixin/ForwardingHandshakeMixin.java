package com.bitaspire.pal.fabric.mixin;

import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.mod.forwarding.LegacyForwarding;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.server.network.ServerHandshakePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * BungeeCord IP forwarding, and Velocity's {@code legacy} mode: the proxy embeds the real
 * address, UUID and properties in the handshake's host field. This reads it before login
 * even starts, so it is ready by the time {@link ForwardingLoginMixin} has a name to key it
 * by.
 *
 * <p>{@code handleIntention} exists under that name across every supported version, unlike
 * the login-side handling it feeds: some versions dispatch straight from here, others hop
 * through a private {@code beginLogin}. Injecting at this method's head sidesteps that.
 */
@Mixin(ServerHandshakePacketListenerImpl.class)
public abstract class ForwardingHandshakeMixin {

    @Shadow
    private Connection connection;

    @Inject(method = "handleIntention", at = @At("HEAD"))
    private void pal$readLegacyForwarding(ClientIntentionPacket packet, CallbackInfo callback) {
        if (!ForwardingRegistry.isLegacyEnabled()) return;

        //? if >=1.19 {
        Optional<ForwardedIdentity> identity = LegacyForwarding.parse(packet.hostName());
        //?} else if >=1.17 {
        /*Optional<ForwardedIdentity> identity = LegacyForwarding.parse(packet.getHostName());
        *///?} else {
        // ClientIntentionPacket has no host accessor at all before 1.17: nothing this old
        // is ever meant to sit behind a proxy (see the local test network's servers.json),
        // so this is a documented gap rather than a reflective workaround for it.
        /*Optional<ForwardedIdentity> identity = Optional.empty();
        *///?}
        identity.ifPresent(value -> ForwardingRegistry.rememberByConnection(connection, value));
    }
}
