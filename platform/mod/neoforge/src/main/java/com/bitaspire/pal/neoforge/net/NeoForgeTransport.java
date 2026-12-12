package com.bitaspire.pal.neoforge.net;

import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//? if >=1.21.11 {
/*import net.minecraft.resources.Identifier;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * NeoForge's half of {@link MessageTransport}.
 *
 * <p>Nothing here is shared with {@code ForgeTransport} on purpose: NeoForge dropped
 * Forge's channel API for payload registration, so the two only look alike from far away.
 * Everything below was read off the NeoForge jar Loom resolved.
 */
public final class NeoForgeTransport implements MessageTransport {

    // The (namespace, path) constructor went private in 1.21, and the class itself was
    // renamed to Identifier in 1.21.11.
    //? if >=1.21.11 {
    /*private static final Identifier HELLO_ID = Identifier.fromNamespaceAndPath("pal", "hello");
    private static final Identifier REALM_ID = Identifier.fromNamespaceAndPath("pal", "realm");
    private static final Identifier STATE_ID = Identifier.fromNamespaceAndPath("pal", "state");
    *///?} else if >=1.21 {
    private static final ResourceLocation HELLO_ID =
            ResourceLocation.fromNamespaceAndPath("pal", "hello");
    private static final ResourceLocation REALM_ID =
            ResourceLocation.fromNamespaceAndPath("pal", "realm");
    private static final ResourceLocation STATE_ID =
            ResourceLocation.fromNamespaceAndPath("pal", "state");
    //?} else {
    /*private static final ResourceLocation HELLO_ID = new ResourceLocation("pal", "hello");
    private static final ResourceLocation REALM_ID = new ResourceLocation("pal", "realm");
    private static final ResourceLocation STATE_ID = new ResourceLocation("pal", "state");
    *///?}

    private static final CustomPacketPayload.Type<Raw> HELLO = new CustomPacketPayload.Type<>(HELLO_ID);
    private static final CustomPacketPayload.Type<Raw> REALM = new CustomPacketPayload.Type<>(REALM_ID);
    private static final CustomPacketPayload.Type<Raw> STATE = new CustomPacketPayload.Type<>(STATE_ID);

    private final Supplier<MinecraftServer> server;

    private Sink sink = (playerId, channel, payload) -> false;

    public NeoForgeTransport(@NotNull Supplier<MinecraftServer> server) {
        this.server = server;
    }

    private static StreamCodec<RegistryFriendlyByteBuf, Raw> codec(CustomPacketPayload.Type<Raw> type) {
        return StreamCodec.of(
                (RegistryFriendlyByteBuf buf, Raw value) -> buf.writeBytes(value.data),
                (RegistryFriendlyByteBuf buf) -> {
                    byte[] data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    return new Raw(type, data);
                });
    }

    /**
     * Called from RegisterPayloadHandlersEvent, which fires during mod loading, long
     * before a server exists. The sink is filled in later by {@link #register}.
     */
    public void declare(@NotNull PayloadRegistrar registrar) {
        registrar.optional()
                .playToClient(HELLO, codec(HELLO), (payload, context) -> { })
                .playToClient(STATE, codec(STATE), (payload, context) -> { })
                .playToServer(REALM, codec(REALM), (payload, context) -> {
                    if (context.player() instanceof ServerPlayer)
                        sink.accept(context.player().getUUID(), RealmMessage.CHANNEL, payload.data);
                });
    }

    @Override
    public void register(@NotNull Sink sink) {
        this.sink = sink;
    }

    @Override
    public void unregister() {
        // Payload types are registered once per mod load and cannot be withdrawn, so the
        // handler is muted instead of removed.
        this.sink = (playerId, channel, payload) -> false;
    }

    @Nullable
    private ServerPlayer player(@NotNull UUID playerId) {
        MinecraftServer running = server.get();
        return running == null ? null : running.getPlayerList().getPlayer(playerId);
    }

    @Override
    public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
        ServerPlayer target = player(playerId);
        if (target == null) return;

        if (HelloMessage.CHANNEL.equals(channel))
            PacketDistributor.sendToPlayer(target, new Raw(HELLO, payload));
        else if (StateMessage.CHANNEL.equals(channel))
            PacketDistributor.sendToPlayer(target, new Raw(STATE, payload));
    }

    private static final class Raw implements CustomPacketPayload {

        private final CustomPacketPayload.Type<Raw> type;
        private final byte[] data;

        private Raw(CustomPacketPayload.Type<Raw> type, byte[] data) {
            this.type = type;
            this.data = data;
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return type;
        }
    }
}
