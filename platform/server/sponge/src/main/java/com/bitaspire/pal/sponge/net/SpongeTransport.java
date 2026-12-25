package com.bitaspire.pal.sponge.net;

import com.bitaspire.pal.mod.net.MessageTransport;
import com.bitaspire.pal.sponge.compat.SpongeApi;
import com.bitaspire.pal.wire.HelloMessage;
import com.bitaspire.pal.wire.RealmMessage;
import com.bitaspire.pal.wire.StateMessage;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.network.channel.raw.RawDataChannel;
import org.spongepowered.api.network.channel.raw.play.RawPlayDataHandler;

import java.util.Optional;
import java.util.UUID;

/**
 * Sponge's half of {@link MessageTransport}.
 *
 * <p>The only loader whose API offers a raw channel outright, so there is no framing to
 * work around: {@code RawDataChannel} has looked like this since API 8.
 *
 * <p>Its handler is the exception. API 11 changed the type parameter from
 * {@code EngineConnection} to {@code EngineConnectionState}, which changes the erased
 * descriptor of {@code handlePayload}, so a handler compiled against either one does not
 * implement the other. {@link SpongeApi#rawPlayHandler} builds it from the interface the
 * server actually loaded instead.
 */
public final class SpongeTransport implements MessageTransport {

    private static final ResourceKey HELLO = key(HelloMessage.CHANNEL);
    private static final ResourceKey REALM = key(RealmMessage.CHANNEL);
    private static final ResourceKey STATE = key(StateMessage.CHANNEL);

    @SuppressWarnings("rawtypes")
    private RawPlayDataHandler handler;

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
    @SuppressWarnings("unchecked")
    public void register(@NotNull Sink sink) {
        handler = SpongeApi.rawPlayHandler((buf, playerId) ->
                sink.accept(playerId, RealmMessage.CHANNEL, buf.readBytes(buf.available())));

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
