package com.bitaspire.pal.forge;

import com.bitaspire.pal.mod.auth.ModPlayers;
import com.bitaspire.pal.mod.auth.RealmEffect;
import com.bitaspire.pal.mod.auth.RealmSpawn;
//? if >=1.19.3 {
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
//?} else {
/*import net.minecraft.core.Registry;
*///?}
import net.minecraft.network.chat.Component;
//? if <1.19 {
/*import net.minecraft.network.chat.TextComponent;
*///?}
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
//? if >=1.21.11 {
/*import net.minecraft.resources.Identifier;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Forge's half of {@link ModPlayers}: the guard decides, this moves.
 *
 * <p>Everything that touches a player is handed to the server thread. The packet gate runs
 * on the netty thread, before vanilla's own hop, so nothing here may assume otherwise.
 */
@SuppressWarnings({"deprecation", "removal"})
public final class ForgePlayers implements ModPlayers {

    private final Supplier<MinecraftServer> server;
    private final Map<UUID, Anchor> anchors = new ConcurrentHashMap<>();

    public ForgePlayers(@NotNull Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @Nullable
    private ServerPlayer player(@NotNull UUID playerId) {
        MinecraftServer running = server.get();
        return running == null ? null : running.getPlayerList().getPlayer(playerId);
    }

    @Override
    public void execute(@NotNull Runnable task) {
        MinecraftServer running = server.get();
        if (running != null) running.execute(task);
    }

    @Override
    public boolean isOnline(@NotNull UUID playerId) {
        return player(playerId) != null;
    }

    @Override
    public void message(@NotNull UUID playerId, @NotNull String text) {
        execute(() -> {
            ServerPlayer player = player(playerId);
            if (player == null) return;

            //? if >=1.19 {
            player.sendSystemMessage(Component.literal(text));
            //?} else {
            /*player.sendMessage(new TextComponent(text), net.minecraft.Util.NIL_UUID);
            *///?}
        });
    }

    @Override
    public void kick(@NotNull UUID playerId, @NotNull String reason) {
        execute(() -> {
            ServerPlayer player = player(playerId);
            if (player == null) return;

            //? if >=1.19 {
            player.connection.disconnect(Component.literal(reason));
            //?} else {
            /*player.connection.disconnect(new TextComponent(reason));
            *///?}
        });
    }

    @Nullable
    @Override
    public InetAddress addressOf(@NotNull UUID playerId) {
        ServerPlayer player = player(playerId);
        if (player == null) return null;

        //? if >=1.20.2 {
        /*SocketAddress remote = player.connection.getConnection().getRemoteAddress();
        *///?} else {
        SocketAddress remote = player.connection.connection.getRemoteAddress();
        //?}
        return remote instanceof InetSocketAddress ? ((InetSocketAddress) remote).getAddress() : null;
    }

    @Override
    public void anchor(@NotNull UUID playerId) {
        execute(() -> {
            ServerPlayer player = player(playerId);
            if (player != null) anchors.put(playerId, Anchor.of(player));
        });
    }

    @Override
    public void restore(@NotNull UUID playerId) {
        Anchor anchor = anchors.get(playerId);
        if (anchor == null) return;

        execute(() -> {
            ServerPlayer player = player(playerId);
            if (player != null) anchor.applyTo(player);
        });
    }

    @Override
    public void forget(@NotNull UUID playerId) {
        anchors.remove(playerId);
    }

    @Override
    public void teleport(@NotNull UUID playerId, @NotNull RealmSpawn spawn) {
        if (!spawn.isEnabled()) return;

        execute(() -> {
            ServerPlayer player = player(playerId);
            MinecraftServer running = server.get();
            if (player == null || running == null) return;

            ServerLevel level = level(running, spawn.getWorld());
            //? if >=1.21.11 {
            /*if (level == null) level = (ServerLevel) player.level();

            // The five-argument teleport, and serverLevel(), are gone in 1.21.11: what is
            // left takes the set of coordinates that stay relative, which for an absolute
            // move is none of them.
            player.teleportTo(level, spawn.getX(), spawn.getY(), spawn.getZ(),
                    java.util.Collections.emptySet(), spawn.getYaw(), spawn.getPitch(), false);
            *///?} else if >=1.19 {
            if (level == null) level = player.serverLevel();

            player.teleportTo(level, spawn.getX(), spawn.getY(), spawn.getZ(), spawn.getYaw(), spawn.getPitch());
            //?} else {
            /*if (level == null) level = (ServerLevel) player.level;

            player.teleportTo(level, spawn.getX(), spawn.getY(), spawn.getZ(), spawn.getYaw(), spawn.getPitch());
            *///?}
            anchors.put(playerId, Anchor.of(player));
        });
    }

    @Override
    public void effects(
            @NotNull UUID playerId,
            @NotNull Collection<RealmEffect> effects,
            @NotNull Collection<String> managed
    ) {
        if (effects.isEmpty() && managed.isEmpty()) return;

        execute(() -> {
            ServerPlayer player = player(playerId);
            if (player == null) return;

            for (String id : managed) remove(player, id);
            for (RealmEffect effect : effects) apply(player, effect);
        });
    }

    @Override
    public void invulnerable(@NotNull UUID playerId, boolean invulnerable) {
        execute(() -> {
            ServerPlayer player = player(playerId);
            // Creative and spectator are invulnerable on their own, and clearing the flag
            // there would be PAL handing out damage nobody asked for.
            if (player != null && (invulnerable || !player.isCreative() && !player.isSpectator()))
                player.setInvulnerable(invulnerable);
        });
    }

    @Nullable
    private static ServerLevel level(@NotNull MinecraftServer running, @NotNull String world) {
        if (world.isEmpty()) return null;

        //? if >=1.21.11 {
        /*Identifier dimension = Identifier.tryParse(world);
        *///?} else {
        ResourceLocation dimension = ResourceLocation.tryParse(world);
        //?}
        if (dimension == null) return null;

        //? if >=1.19.3 {
        return running.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        //?} else {
        /*return running.getLevel(ResourceKey.create(Registry.DIMENSION_REGISTRY, dimension));
        *///?}
    }

    // Effect ids are resolved against the registry rather than hardcoded, so a config can
    // name a modded effect. Three things move here: the registry itself
    // (Registry before 1.19.3, BuiltInRegistries after), what it hands out (effects
    // before 1.20.6, holders after), and ResourceLocation being renamed to Identifier
    // in 1.21.11.
    //? if >=1.21.11 {
    /*private static void apply(@NotNull ServerPlayer player, @NotNull RealmEffect effect) {
        Identifier id = Identifier.tryParse(effect.getId());
        if (id == null) return;

        // getHolder became get when the registry started handing out holders by default.
        BuiltInRegistries.MOB_EFFECT
                .get(ResourceKey.create(Registries.MOB_EFFECT, id))
                .ifPresent(holder -> player.addEffect(new MobEffectInstance(
                        holder, Integer.MAX_VALUE, effect.getAmplifier(), true, false)));
    }

    private static void remove(@NotNull ServerPlayer player, @NotNull String value) {
        Identifier id = Identifier.tryParse(value);
        if (id == null) return;

        BuiltInRegistries.MOB_EFFECT
                .get(ResourceKey.create(Registries.MOB_EFFECT, id))
                .ifPresent(player::removeEffect);
    }
    *///?} else if >=1.20.6 {
    /*private static void apply(@NotNull ServerPlayer player, @NotNull RealmEffect effect) {
        ResourceLocation id = ResourceLocation.tryParse(effect.getId());
        if (id == null) return;

        BuiltInRegistries.MOB_EFFECT
                .getHolder(ResourceKey.create(Registries.MOB_EFFECT, id))
                .ifPresent(holder -> player.addEffect(new MobEffectInstance(
                        holder, Integer.MAX_VALUE, effect.getAmplifier(), true, false)));
    }

    private static void remove(@NotNull ServerPlayer player, @NotNull String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) return;

        BuiltInRegistries.MOB_EFFECT
                .getHolder(ResourceKey.create(Registries.MOB_EFFECT, id))
                .ifPresent(player::removeEffect);
    }
    *///?} else if >=1.19.3 {
    private static void apply(@NotNull ServerPlayer player, @NotNull RealmEffect effect) {
        ResourceLocation id = ResourceLocation.tryParse(effect.getId());
        MobEffect type = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id);
        if (type == null) return;

        player.addEffect(new MobEffectInstance(type, Integer.MAX_VALUE, effect.getAmplifier(), true, false));
    }

    private static void remove(@NotNull ServerPlayer player, @NotNull String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        MobEffect type = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id);
        if (type != null) player.removeEffect(type);
    }
    //?} else {
    /*private static void apply(@NotNull ServerPlayer player, @NotNull RealmEffect effect) {
        ResourceLocation id = ResourceLocation.tryParse(effect.getId());
        MobEffect type = id == null ? null : Registry.MOB_EFFECT.get(id);
        if (type == null) return;

        player.addEffect(new MobEffectInstance(type, Integer.MAX_VALUE, effect.getAmplifier(), true, false));
    }

    private static void remove(@NotNull ServerPlayer player, @NotNull String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        MobEffect type = id == null ? null : Registry.MOB_EFFECT.get(id);
        if (type != null) player.removeEffect(type);
    }
    *///?}

    /** Where a frozen player was standing, so a movement packet can be undone. */
    private static final class Anchor {

        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;

        private Anchor(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        @NotNull
        private static Anchor of(@NotNull ServerPlayer player) {
            //? if >=1.17 {
            return new Anchor(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            //?} else {
            /*return new Anchor(player.getX(), player.getY(), player.getZ(), player.yRot, player.xRot);
            *///?}
        }

        private void applyTo(@NotNull ServerPlayer player) {
            player.connection.teleport(x, y, z, yaw, pitch);
        }

        private boolean holds(double x, double y, double z) {
            return this.x == x && this.y == y && this.z == z;
        }
    }

    /** Whether the player has moved off their anchor. Read from the netty thread. */
    public boolean moved(@NotNull UUID playerId, double x, double y, double z) {
        Anchor anchor = anchors.get(playerId);
        return anchor != null && !anchor.holds(x, y, z);
    }
}
