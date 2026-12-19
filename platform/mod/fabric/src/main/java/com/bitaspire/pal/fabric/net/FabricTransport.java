package com.bitaspire.pal.fabric.net;

import com.bitaspire.pal.mod.net.MessageTransport;
// Used only from the >=1.20.5 branch. Do not let the IDE "optimize" it away:
// The local matrix preprocessor comments the other branch out, so imports look unused.
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
//? if >=1.21.11 {
/*import net.minecraft.resources.Identifier;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}
//? if >=1.20.5 {
/*import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
*///?} else {
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;
//?}

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Fabric's half of {@link MessageTransport}.
 *
 * <p>The networking API changed shape in 1.20.5: raw channel plus byte buffer before it, a
 * registered payload type after. Verified against fabric-networking-api-v1 3.1.9 on 1.20.4
 * and 4.2.0 on 1.20.6.
 */
public final class FabricTransport implements MessageTransport {

    private final Supplier<MinecraftServer> server;

    public FabricTransport(@NotNull Supplier<MinecraftServer> server) {
        this.server = server;
    }

    //? if >=1.21.11 {
    /*@NotNull
    private static Identifier id(@NotNull String channel) {
        String[] parts = channel.split(":", 2);
        return Identifier.fromNamespaceAndPath(parts[0], parts[1]);
    }
    *///?} else if >=1.21 {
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

    @Nullable
    private ServerPlayer player(@NotNull UUID playerId) {
        MinecraftServer running = server.get();
        return running == null ? null : running.getPlayerList().getPlayer(playerId);
    }

    //? if >=1.20.5 {
    /*private static final CustomPacketPayload.Type<Raw> HELLO =
            new CustomPacketPayload.Type<>(id(HelloMessage.CHANNEL));
    private static final CustomPacketPayload.Type<Raw> REALM =
            new CustomPacketPayload.Type<>(id(RealmMessage.CHANNEL));
    private static final CustomPacketPayload.Type<Raw> STATE =
            new CustomPacketPayload.Type<>(id(StateMessage.CHANNEL));

    private static StreamCodec<RegistryFriendlyByteBuf, Raw> codec(CustomPacketPayload.Type<Raw> type) {
        return StreamCodec.of(
                (RegistryFriendlyByteBuf buf, Raw value) -> buf.writeBytes(value.data),
                (RegistryFriendlyByteBuf buf) -> {
                    byte[] data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    return new Raw(type, data);
                });
    }

    private static boolean registered = false;

    // Declares the payload types. Called from mod initialisation rather than from
    // register: a payload type belongs to the loader's global registry, which is meant to
    // be filled while mods load, not when a server starts.
    //
    // Line comments on purpose: this whole branch lives inside a block comment until
    // the local matrix preprocessor activates it, and a javadoc would close that comment early.
    public static void declare() {
        // Payload types are global and cannot be registered twice, but a mod can be
        // initialised once and see several servers inside one JVM.
        if (registered) return;

        // The four registry accessors were renamed after the shorthand in 26.1.
        //? if >=26.1 {
        /^PayloadTypeRegistry.clientboundPlay().register(HELLO, codec(HELLO));
        PayloadTypeRegistry.clientboundPlay().register(STATE, codec(STATE));
        PayloadTypeRegistry.serverboundPlay().register(REALM, codec(REALM));
        ^///?} else {
        PayloadTypeRegistry.playS2C().register(HELLO, codec(HELLO));
        PayloadTypeRegistry.playS2C().register(STATE, codec(STATE));
        PayloadTypeRegistry.playC2S().register(REALM, codec(REALM));
        //?}
        registered = true;
    }

    @Override
    public void register(@NotNull Sink sink) {
        declare();
        ServerPlayNetworking.registerGlobalReceiver(REALM,
                (payload, context) -> sink.accept(context.player().getUUID(), RealmMessage.CHANNEL, payload.data));
    }

    @Override
    public void unregister() {
        ServerPlayNetworking.unregisterGlobalReceiver(REALM.id());
    }

    @Override
    public void send(@NotNull UUID playerId, @NotNull String channel, @NotNull byte[] payload) {
        ServerPlayer target = player(playerId);
        if (target == null) return;

        if (HelloMessage.CHANNEL.equals(channel))
            ServerPlayNetworking.send(target, new Raw(HELLO, payload));
        else if (StateMessage.CHANNEL.equals(channel))
            ServerPlayNetworking.send(target, new Raw(STATE, payload));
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
    *///?} else {
    /** Nothing to declare before 1.20.5: a raw channel needs no registered payload type. */
    public static void declare() {
    }

    @Override
    public void register(@NotNull Sink sink) {
        ServerPlayNetworking.registerGlobalReceiver(id(RealmMessage.CHANNEL),
                (server, player, handler, buf, responseSender) -> {
                    byte[] data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    sink.accept(player.getUUID(), RealmMessage.CHANNEL, data);
                });
    }

    @Override
    public void unregister() {
        ServerPlayNetworking.unregisterGlobalReceiver(id(RealmMessage.CHANNEL));
    }

    @Override
    public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
        ServerPlayer target = player(playerId);
        if (target == null) return;

        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBytes(payload);
        ServerPlayNetworking.send(target, id(channel), buf);
    }
    //?}
}
