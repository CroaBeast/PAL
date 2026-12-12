package com.bitaspire.pal.neoforge.mixin;

import com.bitaspire.pal.neoforge.PALGate;
import com.bitaspire.pal.mod.auth.Restriction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Picking an item up is the server's decision, not a packet, so it cannot be refused at
 * the packet gate like everything else.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void pal$playerTouch(Player entity, CallbackInfo callback) {
        if (!(entity instanceof ServerPlayer)) return;
        if (PALGate.blocks((ServerPlayer) entity, Restriction.ITEM_PICKUP)) callback.cancel();
    }
}
