package com.bitaspire.pal.sponge.mixin;

import com.bitaspire.pal.mod.login.PremiumLogin;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The premium gate on Sponge, and the reason this module builds against Minecraft at all.
 *
 * <p>Identical in shape to the Fabric, Forge and NeoForge ones: {@code handleHello} asks
 * {@code usesAuthentication()} before deciding whether to request encryption, and
 * redirecting that call makes online-mode a per-player answer. Vanilla still runs the
 * handshake and still verifies against Mojang, so none of it is reimplemented here.
 *
 * <p>SpongeVanilla runs Mojang-mapped and this compiles against Mojang-mapped Minecraft,
 * so there is no refmap and nothing to remap. The config is declared through the jar's
 * {@code MixinConfigs} manifest attribute, which is what Sponge's transformation service
 * reads; the plugin metadata has no say in it.
 */
@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class PremiumGateMixin {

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
        /*return server.usesAuthentication() || PremiumLogin.requiresEncryption(packet.name());
        *///?} else {
        return server.usesAuthentication()
                || PremiumLogin.requiresEncryption(packet.getGameProfile().getName());
        //?}
    }
}
