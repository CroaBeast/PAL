package com.bitaspire.pal.sponge.mixin;

import com.bitaspire.pal.mod.login.PremiumLogin;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.api.Sponge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The premium gate again, for SpongeForge on Minecraft 1.16.5.
 *
 * <p>{@link PremiumGateMixin} is the one that matters everywhere else. It cannot apply
 * here: Forge only moved to Mojang names in 1.17, so on 1.16.5 the login handler is
 * {@code net.minecraft.network.login.ServerLoginNetHandler} and its members carry SRG
 * names. Mixin reports a target class it cannot find as a warning rather than a failure,
 * so both configs ship and each platform applies the one whose target exists.
 *
 * <p>Everything the body touches has to be stable under both mappings, which rules out
 * calling Minecraft at all:
 *
 * <ul>
 *   <li>online-mode comes from {@code Sponge.server()}, not from {@code MinecraftServer};</li>
 *   <li>the name comes off the shadowed {@code GameProfile}, which is authlib's class and
 *       is named the same everywhere. The login handler assigns that field from the packet
 *       immediately before the call this redirects, so it is already set.</li>
 * </ul>
 *
 * <p>Written against SRG names by hand because this module compiles with no refmap: see
 * MATRIX.md for why the Mixin annotation processor is not on this build.
 */
@Mixin(targets = "net.minecraft.network.login.ServerLoginNetHandler")
public abstract class LegacyForgePremiumGateMixin {

    /** {@code loginGameProfile}. */
    @Shadow
    private GameProfile field_147337_i;

    /** {@code processLoginStart} redirecting {@code MinecraftServer.usesAuthentication()}. */
    @Redirect(
            method = "func_147316_a",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;func_71266_T()Z"
            )
    )
    private boolean pal$requireEncryptionForPremium(MinecraftServer server) {
        if (Sponge.isServerAvailable() && Sponge.server().isOnlineModeEnabled()) return true;

        String name = field_147337_i == null ? null : field_147337_i.getName();
        return name != null && PremiumLogin.requiresEncryption(name);
    }
}
