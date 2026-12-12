package com.bitaspire.pal.neoforge.mixin;

import com.bitaspire.pal.mod.login.PremiumLogin;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class PremiumGateMixin {

    /**
     * handleHello checks usesAuthentication() to decide whether to request encryption:
     *
     * <pre>
     *   if (this.server.usesAuthentication() &amp;&amp; !this.connection.isMemoryConnection()) {
     *       this.state = State.KEY;
     *       this.connection.send(new ClientboundHelloPacket(...));
     *   }
     * </pre>
     *
     * Redirecting that call gives per-player online-mode. When it returns true, vanilla
     * itself sends the encryption request and verifies against hasJoinedServer in
     * handleKey, so none of the handshake has to be reimplemented.
     */
    @Redirect(
            method = "handleHello",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;usesAuthentication()Z"
            )
    )
    private boolean pal$requireEncryptionForPremium(MinecraftServer server, ServerboundHelloPacket packet) {
        // With online-mode=true the server already authenticates everyone; nothing to decide.
        // The packet became a record in 1.19; before that the name travels in a GameProfile.
        //? if >=1.19 {
        return server.usesAuthentication() || PremiumLogin.requiresEncryption(packet.name());
        //?} else {
        /*return server.usesAuthentication()
                || PremiumLogin.requiresEncryption(packet.getGameProfile().getName());
        *///?}
    }
}
