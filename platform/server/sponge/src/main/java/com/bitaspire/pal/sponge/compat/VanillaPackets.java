package com.bitaspire.pal.sponge.compat;

import com.mojang.authlib.GameProfile;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The two vanilla accessors the mixins read, resolved against the running Minecraft.
 *
 * <p>The mixins compile against 1.16.5 because everything Mixin itself has to resolve has
 * held since then: {@code ServerLoginPacketListenerImpl.handleHello(ServerboundHelloPacket)},
 * {@code ServerHandshakePacketListenerImpl.handleIntention(ClientIntentionPacket)}, the
 * {@code connection} field and {@code MinecraftServer.usesAuthentication()} all keep their
 * Mojang names and descriptors through 26.2. Two plain reads inside the injected bodies
 * did not:
 *
 * <ul>
 *   <li>the login packet became a record in 1.19, so {@code getGameProfile()} became {@code name()};</li>
 *   <li>the handshake packet had no host accessor at all before 1.17, gained
 *       {@code getHostName()} there and {@code hostName()} in 1.19.</li>
 * </ul>
 *
 * <p>Reading those two reflectively is what lets one jar cover the whole range instead of
 * one compiled copy of the mixins per Minecraft bracket. Each accessor is resolved once
 * per packet class, of which a server has exactly one.
 */
@UtilityClass
public class VanillaPackets {

    private final Map<Class<?>, Function<Object, String>> LOGIN_NAMES = new ConcurrentHashMap<>();
    private final Map<Class<?>, Function<Object, String>> HOST_NAMES = new ConcurrentHashMap<>();

    /** The name a client sent in the login packet, or null on a Minecraft this cannot read. */
    @Nullable
    public String loginName(@NotNull Object packet) {
        return LOGIN_NAMES.computeIfAbsent(packet.getClass(), VanillaPackets::resolveLoginName).apply(packet);
    }

    /** The handshake's host field, which is where a proxy hides the forwarded identity. */
    @Nullable
    public String hostName(@NotNull Object packet) {
        return HOST_NAMES.computeIfAbsent(packet.getClass(), VanillaPackets::resolveHostName).apply(packet);
    }

    @NotNull
    private Function<Object, String> resolveLoginName(@NotNull Class<?> type) {
        Method name = method(type, "name");
        if (name != null) return packet -> string(invoke(name, packet));

        Method profile = method(type, "getGameProfile");
        if (profile == null) return packet -> null;

        return packet -> {
            Object value = invoke(profile, packet);
            return value instanceof GameProfile ? ((GameProfile) value).getName() : null;
        };
    }

    @NotNull
    private Function<Object, String> resolveHostName(@NotNull Class<?> type) {
        Method accessor = method(type, "hostName");
        if (accessor == null) accessor = method(type, "getHostName");

        if (accessor != null) {
            Method resolved = accessor;
            return packet -> string(invoke(resolved, packet));
        }

        // 1.16.5 and older: the field is there, the getter is not. Nothing that old is
        // meant to sit behind a proxy, but reading it costs one reflective field access.
        Field field = field(type, "hostName");
        return field == null ? packet -> null : packet -> string(read(field, packet));
    }

    @Nullable
    private Method method(@NotNull Class<?> type, @NotNull String name) {
        try {
            Method method = type.getMethod(name);
            accessible(method);
            return method;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    @Nullable
    private Field field(@NotNull Class<?> type, @NotNull String name) {
        try {
            Field field = type.getDeclaredField(name);
            accessible(field);
            return field;
        } catch (NoSuchFieldException ignored) {
            return null;
        }
    }

    /**
     * Best effort: a public method of a public class needs nothing, and a run where the
     * game classes sit in a module that refuses this still gets a working accessor for
     * everything the module does export.
     */
    private void accessible(@NotNull java.lang.reflect.AccessibleObject member) {
        try {
            member.setAccessible(true);
        } catch (RuntimeException ignored) {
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
    private Object read(@NotNull Field field, @NotNull Object target) {
        try {
            return field.get(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @Nullable
    private String string(@Nullable Object value) {
        return value instanceof String ? (String) value : null;
    }
}
