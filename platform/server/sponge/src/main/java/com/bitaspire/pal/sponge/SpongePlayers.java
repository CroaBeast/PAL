package com.bitaspire.pal.sponge;

import com.bitaspire.pal.mod.auth.ModPlayers;
import com.bitaspire.pal.mod.auth.RealmEffect;
import com.bitaspire.pal.mod.auth.RealmSpawn;
import com.bitaspire.pal.sponge.compat.SpongeApi;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.data.Keys;
import org.spongepowered.api.effect.potion.PotionEffect;
import org.spongepowered.api.effect.potion.PotionEffectType;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.registry.RegistryTypes;
import org.spongepowered.api.util.Ticks;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.math.vector.Vector3d;
import org.spongepowered.plugin.PluginContainer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sponge's half of {@link ModPlayers}: the guard decides, this moves.
 *
 * <p>The only loader whose API is version-independent, so there are no directives here.
 * Section-sign colour codes come out of {@code Messages} already, hence the legacy
 * serializer rather than plain text.
 */
public final class SpongePlayers implements ModPlayers {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final PluginContainer container;
    private final Map<UUID, Anchor> anchors = new ConcurrentHashMap<>();

    public SpongePlayers(@NotNull PluginContainer container) {
        this.container = container;
    }

    @NotNull
    private Optional<ServerPlayer> player(@NotNull UUID playerId) {
        return Sponge.isServerAvailable() ? Sponge.server().player(playerId) : Optional.empty();
    }

    @Override
    public void execute(@NotNull Runnable task) {
        if (Sponge.isServerAvailable()) Sponge.server().scheduler().executor(container).execute(task);
    }

    @Override
    public boolean isOnline(@NotNull UUID playerId) {
        return player(playerId).isPresent();
    }

    @Override
    public void message(@NotNull UUID playerId, @NotNull String text) {
        execute(() -> player(playerId).ifPresent(player -> player.sendMessage(component(text))));
    }

    @Override
    public void kick(@NotNull UUID playerId, @NotNull String reason) {
        execute(() -> player(playerId).ifPresent(player -> player.kick(component(reason))));
    }

    @Nullable
    @Override
    public InetAddress addressOf(@NotNull UUID playerId) {
        Optional<ServerPlayer> player = player(playerId);
        if (!player.isPresent()) return null;

        InetSocketAddress remote = SpongeApi.addressOf(player.get());
        return remote == null ? null : remote.getAddress();
    }

    @Override
    public void anchor(@NotNull UUID playerId) {
        execute(() -> player(playerId).ifPresent(player -> anchors.put(playerId, Anchor.of(player))));
    }

    @Override
    public void restore(@NotNull UUID playerId) {
        Anchor anchor = anchors.get(playerId);
        if (anchor == null) return;

        execute(() -> player(playerId).ifPresent(anchor::applyTo));
    }

    @Override
    public void forget(@NotNull UUID playerId) {
        anchors.remove(playerId);
    }

    @Override
    public void teleport(@NotNull UUID playerId, @NotNull RealmSpawn spawn) {
        if (!spawn.isEnabled()) return;

        execute(() -> player(playerId).ifPresent(player -> {
            ServerWorld world = world(spawn.getWorld()).orElse(player.world());
            Vector3d position = new Vector3d(spawn.getX(), spawn.getY(), spawn.getZ());

            // Sponge orders rotation as pitch, yaw, roll.
            player.setLocationAndRotation(
                    ServerLocation.of(world, position),
                    new Vector3d(spawn.getPitch(), spawn.getYaw(), 0.0D));
            anchors.put(playerId, Anchor.of(player));
        }));
    }

    @Override
    public void effects(
            @NotNull UUID playerId,
            @NotNull Collection<RealmEffect> effects,
            @NotNull Collection<String> managed
    ) {
        if (effects.isEmpty() && managed.isEmpty()) return;

        execute(() -> player(playerId).ifPresent(player -> {
            List<PotionEffect> current = new ArrayList<>(player.get(Keys.POTION_EFFECTS).orElse(new ArrayList<>()));
            current.removeIf(effect -> managed.contains(id(effect.type())));

            for (RealmEffect effect : effects) {
                type(effect.getId()).ifPresent(type -> current.add(PotionEffect.builder()
                        .potionType(type)
                        .duration(Ticks.of(Integer.MAX_VALUE))
                        .amplifier(effect.getAmplifier())
                        .ambient(true)
                        .showParticles(false)
                        .build()));
            }

            player.offer(Keys.POTION_EFFECTS, current);
        }));
    }

    @Override
    public void invulnerable(@NotNull UUID playerId, boolean invulnerable) {
        execute(() -> player(playerId).ifPresent(player -> player.offer(Keys.INVULNERABLE, invulnerable)));
    }

    @NotNull
    private static Component component(@NotNull String text) {
        return LEGACY.deserialize(text);
    }

    @NotNull
    private static Optional<ServerWorld> world(@NotNull String world) {
        if (world.isEmpty()) return Optional.empty();

        ResourceKey key = ResourceKey.resolve(world);
        return Sponge.server().worldManager().world(key);
    }

    @NotNull
    private static Optional<PotionEffectType> type(@NotNull String id) {
        return RegistryTypes.POTION_EFFECT_TYPE.get().findValue(ResourceKey.resolve(id));
    }

    @NotNull
    private static String id(@NotNull PotionEffectType type) {
        return RegistryTypes.POTION_EFFECT_TYPE.get()
                .findValueKey(type)
                .map(ResourceKey::asString)
                .orElse("");
    }

    /** Where a frozen player was standing, so a movement can be undone. */
    private static final class Anchor {

        private final ServerLocation location;
        private final Vector3d rotation;

        private Anchor(ServerLocation location, Vector3d rotation) {
            this.location = location;
            this.rotation = rotation;
        }

        @NotNull
        private static Anchor of(@NotNull ServerPlayer player) {
            return new Anchor(player.serverLocation(), player.rotation());
        }

        private void applyTo(@NotNull ServerPlayer player) {
            player.setLocationAndRotation(location, rotation);
        }

        private boolean holds(@NotNull Vector3d position) {
            return location.position().equals(position);
        }
    }

    /** Whether the player has moved off their anchor. */
    public boolean moved(@NotNull UUID playerId, @NotNull Vector3d position) {
        Anchor anchor = anchors.get(playerId);
        return anchor != null && !anchor.holds(position);
    }
}
