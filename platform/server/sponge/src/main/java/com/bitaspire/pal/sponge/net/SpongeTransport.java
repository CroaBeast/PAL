package com.bitaspire.pal.sponge.net;

import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
//? if >=1.21 {
import org.spongepowered.api.network.EngineConnectionState;
//?} else {
/*import org.spongepowered.api.network.EngineConnection;
import org.spongepowered.api.network.ServerSideConnection;
*///?}
import org.spongepowered.api.network.channel.raw.RawDataChannel;
import org.spongepowered.api.network.channel.raw.play.RawPlayDataHandler;

import java.util.Optional;
import java.util.UUID;

/**
 * Sponge's half of {@link MessageTransport}.
 *
 * <p>The only loader whose API offers a raw channel outright, so there is no framing to
 * work around and no version split: {@code RawDataChannel} has looked like this since
 * API 8.
 */
public final class SpongeTransport implements MessageTransport {

    private static final ResourceKey HELLO = key(HelloMessage.CHANNEL);
    private static final ResourceKey REALM = key(RealmMessage.CHANNEL);
    private static final ResourceKey STATE = key(StateMessage.CHANNEL);

    // API 12 hands the handler a connection state, which for a joined player is the
    // ServerPlayer itself. API 8 hands it the connection, and the player comes off that.
    //? if >=1.21 {
    private RawPlayDataHandler<EngineConnectionState> handler;
    //?} else {
    /*private RawPlayDataHandler<EngineConnection> handler;
    *///?}

    @NotNull
    private static ResourceKey key(@NotNull String channel) {
        String[] parts = channel.split(":", 2);
        return ResourceKey.of(parts[0], parts[1]);
    }

    @NotNull
    private static RawDataChannel channel(@NotNull ResourceKey key) {
        return Sponge.channelManager().ofType(key, RawDataChannel.class);
    }

    @Override
    public void register(@NotNull Sink sink) {
        //? if >=1.21 {
        handler = (buf, state) -> {
            if (!(state instanceof ServerPlayer)) return;

            byte[] data = buf.readBytes(buf.available());
            sink.accept(((ServerPlayer) state).uniqueId(), RealmMessage.CHANNEL, data);
        };
        //?} else {
        /*handler = (buf, connection) -> {
            if (!(connection instanceof ServerSideConnection)) return;

            byte[] data = buf.readBytes(buf.available());
            sink.accept(((ServerSideConnection) connection).profile().uniqueId(), RealmMessage.CHANNEL, data);
        };
        *///?}
        channel(REALM).play().addHandler(handler);
    }

    @Override
    public void unregister() {
        if (handler == null) return;

        channel(REALM).play().removeHandler(handler);
        handler = null;
    }

    @Override
    public void send(@NotNull UUID playerId, @NotNull String channel, byte @NotNull [] payload) {
        ResourceKey key;
        if (HelloMessage.CHANNEL.equals(channel)) key = HELLO;
        else if (StateMessage.CHANNEL.equals(channel)) key = STATE;
        else return;

        Optional<ServerPlayer> target = Sponge.server().player(playerId);
        target.ifPresent(player -> channel(key).play().sendTo(player, buf -> buf.writeBytes(payload)));
    }
}
