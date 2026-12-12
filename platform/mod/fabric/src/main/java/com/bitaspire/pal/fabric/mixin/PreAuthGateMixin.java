package com.bitaspire.pal.fabric.mixin;

import com.bitaspire.pal.fabric.PALGate;
import com.bitaspire.pal.mod.auth.Restriction;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.19 {
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
//?}
//? if >=1.20.5 {
/*import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
*///?}

/**
 * The pre-auth gate, one packet at a time.
 *
 * <p>It sits at the head of each handler, which is <em>before</em> vanilla hops to the
 * server thread in {@code PacketUtils.ensureRunningOnSameThread}. Cancelling here drops
 * the packet without it ever being scheduled, and nothing in this class may touch the
 * world: it asks {@link PALGate}, which only reads memory.
 *
 * <p>Damage and item pickup are not packets and are handled elsewhere: damage by keeping
 * a frozen player invulnerable, pickup by {@code ItemEntityMixin}.
 *
 * <p>Commands travelled inside the chat packet until 1.19 gave them one of their own,
 * which is the only shape difference across this tree.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PreAuthGateMixin {

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void pal$move(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        // A packet that carries no position returns the player's own, so looking around
        // stays free while walking does not. The position went behind getters in 1.15.
        //? if >=1.15 {
        if (PALGate.blocksMove(player,
                packet.getX(player.getX()), packet.getY(player.getY()), packet.getZ(player.getZ())))
            callback.cancel();
        //?} else {
        /*if (PALGate.blocksMove(player,
                packet.getX(player.x), packet.getY(player.y), packet.getZ(player.z)))
            callback.cancel();
        *///?}
    }

    //? if >=1.19 {
    @Inject(method = "handleChat", at = @At("HEAD"), cancellable = true)
    private void pal$chat(ServerboundChatPacket packet, CallbackInfo callback) {
        if (PALGate.blocks(player, Restriction.CHAT)) callback.cancel();
    }

    @Inject(method = "handleChatCommand", at = @At("HEAD"), cancellable = true)
    private void pal$command(ServerboundChatCommandPacket packet, CallbackInfo callback) {
        if (PALGate.blocksCommand(player, packet.command())) callback.cancel();
    }
    //?} else {
    /*@Inject(method = "handleChat", at = @At("HEAD"), cancellable = true)
    private void pal$chat(ServerboundChatPacket packet, CallbackInfo callback) {
        String message = packet.getMessage();
        boolean blocked = message.startsWith("/")
                ? PALGate.blocksCommand(player, message)
                : PALGate.blocks(player, Restriction.CHAT);

        if (blocked) callback.cancel();
    }
    *///?}

    //? if >=1.20.5 {
    /*@Inject(method = "handleSignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void pal$signedCommand(ServerboundChatCommandSignedPacket packet, CallbackInfo callback) {
        if (PALGate.blocksCommand(player, packet.command())) callback.cancel();
    }
    *///?}

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void pal$playerAction(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        // By name rather than by constant: the offhand swap is called SWAP_HELD_ITEMS
        // before 1.16 and SWAP_ITEM_WITH_OFFHAND after, and a switch over the enum
        // would not compile on both.
        String action = packet.getAction().name();
        Restriction restriction;

        if (action.startsWith("DROP_")) restriction = Restriction.ITEM_DROP;
        else if (action.startsWith("SWAP_")) restriction = Restriction.INVENTORY;
        else if (action.endsWith("_DESTROY_BLOCK")) restriction = Restriction.BLOCK_BREAK;
        else return;

        if (PALGate.blocks(player, restriction)) callback.cancel();
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void pal$useItemOn(ServerboundUseItemOnPacket packet, CallbackInfo callback) {
        // Right-clicking a block is either placing one or opening something, and a realm
        // can refuse those separately.
        if (PALGate.blocks(player, Restriction.BLOCK_PLACE) || PALGate.blocks(player, Restriction.INTERACT))
            callback.cancel();
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void pal$useItem(ServerboundUseItemPacket packet, CallbackInfo callback) {
        if (PALGate.blocks(player, Restriction.INTERACT)) callback.cancel();
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void pal$interact(ServerboundInteractPacket packet, CallbackInfo callback) {
        if (PALGate.blocks(player, Restriction.INTERACT)) callback.cancel();
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void pal$containerClick(ServerboundContainerClickPacket packet, CallbackInfo callback) {
        if (PALGate.blocks(player, Restriction.INVENTORY)) callback.cancel();
    }
}
