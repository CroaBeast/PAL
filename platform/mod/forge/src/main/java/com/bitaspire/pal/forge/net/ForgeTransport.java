package com.bitaspire.pal.forge.net;

import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
//? if >=1.21.11 {
/*import net.minecraft.resources.Identifier;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
//? if >=1.20.2 {
/*import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.network.PacketDistributor;
*///?} else {
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
//? if >=1.18.2 {
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;
//?} else if >=1.17 {
/*import net.minecraftforge.fmllegacy.network.NetworkRegistry;
import net.minecraftforge.fmllegacy.network.event.EventNetworkChannel;
*///?} else {
/*import net.minecraftforge.fml.network.NetworkRegistry;
import net.minecraftforge.fml.network.event.EventNetworkChannel;
*///?}
//?}

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Forge's half of {@link MessageTransport}.
 *
 * <p>Deliberately the <em>event</em> channel and not SimpleChannel. SimpleChannel runs on
 * IndexedMessageCodec, which writes a message index into the payload so mods can negotiate
 * with each other. A proxy does not speak that: it would read PAL's signed frame with a
 * byte of Forge bookkeeping in front and drop every message without a word.
 *
 * <p>Forge moved the channel builder in 1.20.2 and moved EventNetworkChannel out of the
 * {@code network.event} package in the same release. Vanilla moved
 * ClientboundCustomPayloadPacket from {@code protocol.game} to {@code protocol.common} in
 * that same version, when the configuration phase landed.
 *
 * <p>The channels are built by {@link #declare()} during mod construction, not when the
 * host binds this. Forge locks the network registry once mod loading is over, and
 * creating a channel from {@code ServerStartingEvent} dies with "Registration of impl
 * channels is locked". The sink arrives later, when the server is actually starting,
 * which is why it is a field rather than a constructor argument.
 */
public final class ForgeTransport implements MessageTransport {

    private static final String PROTOCOL = "1";

    private final Supplier<MinecraftServer> server;

    // pal:hello and pal:state go out, pal:realm comes in. A channel has to exist before
    // anything can travel on it, so all three are registered together.
    private final Map<String, EventNetworkChannel> outbound = new HashMap<>();
    private EventNetworkChannel realm;

    private Sink sink = (playerId, channel, payload) -> false;

    public ForgeTransport(@NotNull Supplier<MinecraftServer> server) {
        this.server = server;
    }

    // ResourceLocation was renamed to Identifier in 1.21.11. The named factory exists
    // from 1.18.2 onward, while the 1.8-1.17 range still needs the constructor.
    //? if >=1.21.11 {
    /*@NotNull
    private static Identifier id(@NotNull String channel) {
        String[] parts = channel.split(":", 2);
        return Identifier.fromNamespaceAndPath(parts[0], parts[1]);
    }
    *///?} else if >=1.18.2 {
    /*@NotNull
    private static ResourceLocation id(@NotNull String channel) {
        String[] parts = channel.split(":", 2);
        return ResourceLocation.fromNamespaceAndPath(parts[0], parts[1]);
    }
    *///?} else {
    @NotNull
    private static ResourceLocation id(@NotNull String channel) {
        String[] parts = channel.split(":", 2);
        return new ResourceLocation(parts[0], parts[1]);
    }
    //?}

    @NotNull
    private static EventNetworkChannel channel(@NotNull String name) {
        //? if >=1.20.2 {
        /*return ChannelBuilder.named(id(name))
                .networkProtocolVersion(Integer.parseInt(PROTOCOL))
                .optional()
                .eventNetworkChannel();
        *///?} else {
        return NetworkRegistry.newEventChannel(
                id(name), () -> PROTOCOL, version -> true, version -> true);
        //?}
    }

    @Nullable
    private ServerPlayer player(@NotNull UUID playerId) {
        MinecraftServer running = server.get();
        return running == null ? null : running.getPlayerList().getPlayer(playerId);
    }

    /**
     * Creates the channels. Called from the mod constructor: Forge locks the network
     * registry when mod loading ends, and a channel created after that throws.
     */
    public void declare() {
        outbound.put(HelloMessage.CHANNEL, channel(HelloMessage.CHANNEL));
        outbound.put(StateMessage.CHANNEL, channel(StateMessage.CHANNEL));
        realm = channel(RealmMessage.CHANNEL);

        // The Context moved out from behind a Supplier in 1.20.2.
        realm.addListener(event -> {
            //? if >=1.20.2 {
            /*ServerPlayer sender = event.getSource().getSender();
            *///?} else {
            ServerPlayer sender = event.getSource().get().getSender();
            //?}
            FriendlyByteBuf buf = event.getPayload();
            if (sender == null || buf == null) return;

            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            sink.accept(sender.getUUID(), RealmMessage.CHANNEL, data);

            //? if >=1.20.2 {
            /*event.getSource().setPacketHandled(true);
            *///?} else {
            event.getSource().get().setPacketHandled(true);
            //?}
        });
    }

    @Override
    public void register(@NotNull Sink sink) {
        this.sink = sink;
    }

    @Override
    public void unregister() {
        // The channels live as long as the mod does, so the handler is muted rather than
        // removed: Forge has no way to withdraw one.
        this.sink = (playerId, channel, payload) -> false;
    }

    /**
     * EventNetworkChannel only gained a send method in 1.20.2. Before that the channel is
     * receive-only, so the packet goes out the vanilla way.
     */
    @Override
    public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
        ServerPlayer target = player(playerId);
        if (target == null || !outbound.containsKey(channel)) return;

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer(payload.length));
        buf.writeBytes(payload);

        //? if >=1.20.2 {
        /*outbound.get(channel).send(buf, PacketDistributor.PLAYER.with(target));
        *///?} else {
        target.connection.send(new ClientboundCustomPayloadPacket(id(channel), buf));
        //?}
    }
}
