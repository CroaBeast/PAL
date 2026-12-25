package com.bitaspire.pal.sponge.compat;

import lombok.Getter;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Event;
import org.spongepowered.api.event.message.PlayerChatEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;
import org.spongepowered.api.network.RemoteConnection;
import org.spongepowered.api.network.ServerSideConnection;
import org.spongepowered.api.network.channel.ChannelBuf;
import org.spongepowered.api.network.channel.raw.play.RawPlayDataHandler;
import org.spongepowered.api.profile.GameProfile;

import java.net.InetSocketAddress;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The SpongeAPI members that moved between API 8 and API 20, resolved against whatever
 * the server is running rather than against what PAL compiled with.
 *
 * <p>PAL compiles against API 8, the floor of the supported range, and everything it
 * touches has kept its name and its erased descriptor since then except these three:
 *
 * <table>
 *   <tr><th></th><th>API 8</th><th>API 11+</th></tr>
 *   <tr><td>raw channel handler</td><td>{@code RawPlayDataHandler<EngineConnection>}</td>
 *       <td>{@code RawPlayDataHandler<EngineConnectionState>}</td></tr>
 *   <tr><td>player left</td><td>{@code ServerSideConnectionEvent.Disconnect}</td>
 *       <td>{@code ServerSideConnectionEvent.Leave}</td></tr>
 *   <tr><td>chat</td><td>player rides the cause</td><td>{@code PlayerChatEvent.player()}</td></tr>
 * </table>
 *
 * <p>None of these can be answered by a compiled reference: a handler compiled against
 * API 8 declares {@code handlePayload(ChannelBuf, EngineConnection)}, which does not
 * implement API 11's abstract method, and a {@code @Listener} whose parameter class is
 * absent fails the whole class's listener scan rather than being skipped. So the handler
 * is a {@link Proxy} over the loaded interface and the quit event is registered by class.
 */
@UtilityClass
public class SpongeApi {

    /** {@code Leave} from API 11 on; before it, {@code Disconnect} was the one that carried the player. */
    @Getter
    private final Class<Event> quitEvent = resolveQuitEvent();

    private final Method QUIT_PLAYER = method(quitEvent, "player");

    /** API 11 moved the chat player onto the event. Before that it only rode the cause. */
    private final Method CHAT_PLAYER = method(PlayerChatEvent.class, "player");

    /** API 8's connection carries the profile; API 11's state is the player itself. */
    private final Method CONNECTION_PROFILE = method(ServerSideConnection.class, "profile");

    /**
     * API 8 returns {@code ServerPlayerConnection} here and API 11 returns
     * {@code ServerSideConnection}. The return type is part of the descriptor, so a
     * compiled call resolves on one line and throws {@code NoSuchMethodError} on the
     * other; only the interface the server loaded knows which it is.
     */
    private final Method PLAYER_CONNECTION = method(ServerPlayer.class, "connection");

    @SuppressWarnings("unchecked")
    private Class<Event> resolveQuitEvent() {
        Class<?> leave = type("org.spongepowered.api.event.network.ServerSideConnectionEvent$Leave");
        return (Class<Event>) (leave != null ? leave : ServerSideConnectionEvent.Disconnect.class);
    }

    /** The player behind a {@link #getQuitEvent()} instance, whichever of the two it is. */
    @Nullable
    public UUID quitPlayerId(@NotNull Event event) {
        if (QUIT_PLAYER == null) return null;

        Object player = invoke(QUIT_PLAYER, event);
        return player instanceof ServerPlayer ? ((ServerPlayer) player).uniqueId() : null;
    }

    /** Empty on API 8, where the event has no accessor and the cause is the only source. */
    @NotNull
    @SuppressWarnings("unchecked")
    public Optional<ServerPlayer> chatPlayer(@NotNull PlayerChatEvent event) {
        if (CHAT_PLAYER == null) return Optional.empty();

        Object player = invoke(CHAT_PLAYER, event);
        return player instanceof Optional ? (Optional<ServerPlayer>) player : Optional.empty();
    }

    /** The address a player connected from, or null when the connection is already gone. */
    @Nullable
    public InetSocketAddress addressOf(@NotNull ServerPlayer player) {
        if (PLAYER_CONNECTION == null) return null;

        Object connection = invoke(PLAYER_CONNECTION, player);
        return connection instanceof RemoteConnection ? ((RemoteConnection) connection).address() : null;
    }

    /**
     * A raw play handler whose method descriptor is taken from the interface the server
     * loaded, so the same jar satisfies both parameterizations.
     */
    @NotNull
    @SuppressWarnings("rawtypes")
    public RawPlayDataHandler rawPlayHandler(@NotNull BiConsumer<ChannelBuf, UUID> body) {
        InvocationHandler handler = (proxy, method, args) -> {
            switch (method.getName()) {
                case "handlePayload":
                    UUID playerId = payloadPlayerId(args[1]);
                    if (playerId != null) body.accept((ChannelBuf) args[0], playerId);
                    return null;
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                default:
                    return "PAL-" + RawPlayDataHandler.class.getSimpleName();
            }
        };

        return (RawPlayDataHandler) Proxy.newProxyInstance(
                RawPlayDataHandler.class.getClassLoader(),
                new Class<?>[]{RawPlayDataHandler.class},
                handler);
    }

    @Nullable
    private UUID payloadPlayerId(@Nullable Object source) {
        if (source instanceof ServerPlayer) return ((ServerPlayer) source).uniqueId();
        if (CONNECTION_PROFILE == null || !(source instanceof ServerSideConnection)) return null;

        Object profile = invoke(CONNECTION_PROFILE, source);
        return profile instanceof GameProfile ? ((GameProfile) profile).uniqueId() : null;
    }

    @Nullable
    private Method method(@Nullable Class<?> owner, @NotNull String name) {
        if (owner == null) return null;

        try {
            return owner.getMethod(name);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    @Nullable
    private Object invoke(@NotNull Method method, @NotNull Object target) {
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @Nullable
    private Class<?> type(@NotNull String name) {
        try {
            return Class.forName(name, false, SpongeApi.class.getClassLoader());
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }
}
