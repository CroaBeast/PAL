package com.bitaspire.pal.sponge;

import com.bitaspire.pal.mod.auth.PreAuthGuard;
import com.bitaspire.pal.mod.auth.Restriction;
import com.bitaspire.pal.sponge.compat.SpongeApi;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Cancellable;
import org.spongepowered.api.event.Event;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.block.ChangeBlockEvent;
import org.spongepowered.api.event.block.InteractBlockEvent;
import org.spongepowered.api.event.command.ExecuteCommandEvent;
import org.spongepowered.api.event.entity.DamageEntityEvent;
import org.spongepowered.api.event.entity.MoveEntityEvent;
import org.spongepowered.api.event.item.inventory.ChangeInventoryEvent;
import org.spongepowered.api.event.item.inventory.DropItemEvent;
import org.spongepowered.api.event.item.inventory.InteractItemEvent;
import org.spongepowered.api.event.message.PlayerChatEvent;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * The pre-auth gate on Sponge.
 *
 * <p>The other three loaders refuse packets from a mixin, because they have Minecraft on
 * the classpath. A SpongeAPI plugin has events instead, which is a coarser but far more
 * stable surface: every listener below has looked like this since API 8.
 */
public final class PreAuthListener {

    private final Supplier<PreAuthGuard> guard;

    public PreAuthListener(@NotNull Supplier<PreAuthGuard> guard) {
        this.guard = guard;
    }

    @Listener(order = Order.FIRST)
    public void onMove(MoveEntityEvent event) {
        if (!(event.entity() instanceof ServerPlayer)) return;

        ServerPlayer player = (ServerPlayer) event.entity();
        if (event.destinationPosition().equals(event.originalPosition())) return;
        if (!blocks(player, Restriction.MOVEMENT)) return;

        // Sponge can simply hold the player where they were, so unlike the mixin loaders
        // there is nothing to teleport back.
        event.setDestinationPosition(event.originalPosition());
        event.setCancelled(true);
    }

    /**
     * API 11 split PlayerChatEvent into Decorate and Submit and moved the player onto the
     * event; before that there was a single cancellable event and the player only rode the
     * cause. Listening on the parent covers both, because only one half of the split is
     * Cancellable and it is the half worth refusing.
     */
    @Listener(order = Order.FIRST)
    public void onChat(PlayerChatEvent event) {
        if (!(event instanceof Cancellable)) return;

        ServerPlayer player = event.cause().first(ServerPlayer.class)
                .orElseGet(() -> SpongeApi.chatPlayer(event).orElse(null));

        if (player != null && blocks(player, Restriction.CHAT)) ((Cancellable) event).setCancelled(true);
    }

    @Listener(order = Order.FIRST)
    public void onCommand(ExecuteCommandEvent.Pre event) {
        Optional<ServerPlayer> player = event.commandCause().first(ServerPlayer.class);
        if (!player.isPresent()) return;

        PreAuthGuard current = guard.get();
        if (current != null && current.blocksCommand(player.get().uniqueId(), event.command()))
            event.setCancelled(true);
    }

    @Listener(order = Order.FIRST)
    public void onPrimaryBlock(InteractBlockEvent.Primary event) {
        cancel(event, Restriction.BLOCK_BREAK);
    }

    @Listener(order = Order.FIRST)
    public void onSecondaryBlock(InteractBlockEvent.Secondary event) {
        // Right-clicking a block is either placing one or opening something, and a realm
        // can refuse those separately.
        if (!cancel(event, Restriction.BLOCK_PLACE)) cancel(event, Restriction.INTERACT);
    }

    @Listener(order = Order.FIRST)
    public void onChangeBlock(ChangeBlockEvent.All event) {
        if (!cancel(event, Restriction.BLOCK_PLACE)) cancel(event, Restriction.BLOCK_BREAK);
    }

    @Listener(order = Order.FIRST)
    public void onInteractItem(InteractItemEvent event) {
        cancel(event, Restriction.INTERACT);
    }

    @Listener(order = Order.FIRST)
    public void onInventory(ChangeInventoryEvent event) {
        cancel(event, Restriction.INVENTORY);
    }

    @Listener(order = Order.FIRST)
    public void onPickup(ChangeInventoryEvent.Pickup event) {
        cancel(event, Restriction.ITEM_PICKUP);
    }

    @Listener(order = Order.FIRST)
    public void onDrop(DropItemEvent.Pre event) {
        cancel(event, Restriction.ITEM_DROP);
    }

    @Listener(order = Order.FIRST)
    public void onDamage(DamageEntityEvent event) {
        if (!(event.entity() instanceof ServerPlayer)) return;
        if (blocks((ServerPlayer) event.entity(), Restriction.DAMAGE)) event.setCancelled(true);
    }

    /** @return true when the event was cancelled */
    private boolean cancel(@NotNull Event event, @NotNull Restriction restriction) {
        if (!(event instanceof Cancellable)) return false;

        Optional<ServerPlayer> player = event.cause().first(ServerPlayer.class);
        if (!player.isPresent() || !blocks(player.get(), restriction)) return false;

        ((Cancellable) event).setCancelled(true);
        return true;
    }

    private boolean blocks(@NotNull ServerPlayer player, @NotNull Restriction restriction) {
        PreAuthGuard current = guard.get();
        return current != null && current.blocks(player.uniqueId(), restriction);
    }
}
