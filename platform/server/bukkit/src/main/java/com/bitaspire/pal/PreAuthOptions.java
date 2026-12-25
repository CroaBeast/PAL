package com.bitaspire.pal;

import com.bitaspire.pal.wire.Realm;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import me.croabeast.file.ConfigurableFile;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
final class PreAuthOptions {

    private final int timeoutSeconds;
    private final boolean kickOnTimeout;
    @NotNull
    private final Realm defaultRealm;
    @NotNull
    private final Map<Realm, RealmOptions> realms;
    @NotNull
    private final Set<PotionEffectType> managedEffects;
    private final boolean roleMessages;
    @NotNull
    private final String roleSecret;
    private final int roleSkewSeconds;
    private final boolean trustProxyAddress;

    @NotNull
    static PreAuthOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "security");
            file.saveDefaults();

            ConfigurableFile bridge = new ConfigurableFile(plugin, "bridge");
            bridge.saveDefaults();

            RestrictionOptions legacy = restrictions(file, "auth.pre-auth-restrictions", defaultCommands(), true);
            Map<Realm, RealmOptions> realms = new EnumMap<>(Realm.class);
            realms.put(Realm.AUTH, realm(file, "auth", legacy, true));
            realms.put(Realm.LOBBY, realm(file, "lobby", RestrictionOptions.open(defaultCommands()), false));
            realms.put(Realm.LIMBO, realm(file, "limbo", RestrictionOptions.limbo(defaultCommands()), false));

            Set<PotionEffectType> managedEffects = new HashSet<>();
            for (RealmOptions options : realms.values()) {
                for (PotionEffect effect : options.getEffects()) managedEffects.add(effect.getType());
            }

            return new PreAuthOptions(
                    ConfigValues.integer(file, "auth.login.timeout-seconds", 90),
                    ConfigValues.bool(file, "auth.login.kick-on-timeout", true),
                    Realm.from(ConfigValues.nonBlank(file, "auth.realms.default", "AUTO"), Realm.AUTO),
                    realms,
                    managedEffects,
                    ConfigValues.bool(file, "auth.realms.proxy-message.enabled", true),
                    ConfigValues.nonBlank(bridge, "bridge.sec.secret", "change-me"),
                    ConfigValues.integer(bridge, "bridge.sec.skew", 15),
                    ConfigValues.bool(bridge, "bridge.net.trust-proxy-address", false)
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load pre-auth options: " + exception.getMessage());
            return defaults();
        }
    }

    @NotNull
    static PreAuthOptions defaults() {
        Map<Realm, RealmOptions> realms = new EnumMap<>(Realm.class);
        Set<String> allowed = defaultCommands();
        realms.put(Realm.AUTH, new RealmOptions(SpawnOptions.disabled(), RestrictionOptions.auth(allowed), Collections.emptySet()));
        realms.put(Realm.LOBBY, new RealmOptions(SpawnOptions.disabled(), RestrictionOptions.open(allowed), Collections.emptySet()));
        realms.put(Realm.LIMBO, new RealmOptions(SpawnOptions.disabled(), RestrictionOptions.limbo(allowed), Collections.emptySet()));

        return new PreAuthOptions(
                90, true,
                Realm.AUTO,
                realms,
                Collections.emptySet(),
                true,
                "change-me",
                15,
                false
        );
    }

    @NotNull
    RealmOptions realm(@NotNull Realm realm) {
        RealmOptions options = realms.get(realm);
        return options == null ? realms.get(Realm.AUTH) : options;
    }

    @NotNull
    private static Set<String> defaultCommands() {
        return new HashSet<>(Arrays.asList("login", "l", "register", "reg", "pal2fa", "2fa"));
    }

    @NotNull
    private static String clean(@NotNull String command) {
        String value = command.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("/")) value = value.substring(1);

        int space = value.indexOf(' ');
        if (space >= 0) value = value.substring(0, space);

        int namespace = value.indexOf(':');
        return namespace >= 0 ? value.substring(namespace + 1) : value;
    }


    @NotNull
    private static Set<String> stringSet(Object value) {
        Set<String> result = new HashSet<>();

        if (value instanceof Iterable) {
            for (Object entry : (Iterable<?>) value) {
                if (entry != null) result.add(String.valueOf(entry));
            }
            return result;
        }

        if (value instanceof String && !((String) value).trim().isEmpty()) {
            result.add((String) value);
        }

        return result;
    }

    @NotNull
    private static RealmOptions realm(
            @NotNull ConfigurableFile file,
            @NotNull String name,
            @NotNull RestrictionOptions fallbackRestrictions,
            boolean legacyAuth
    ) {
        String root = "auth.realms." + name;
        SpawnOptions spawn = spawn(file, root + ".spawn");
        RestrictionOptions restrictions = restrictions(file, root + ".restrictions", fallbackRestrictions);
        Set<PotionEffect> effects = effects(file.get(root + ".effects", Collections.emptyList()));

        if (legacyAuth && !hasAny(file, root + ".restrictions")) restrictions = fallbackRestrictions;
        return new RealmOptions(spawn, restrictions, effects);
    }

    @NotNull
    private static RestrictionOptions restrictions(
            @NotNull ConfigurableFile file,
            @NotNull String path,
            @NotNull Set<String> defaultAllowed,
            boolean defaultEnabled
    ) {
        return new RestrictionOptions(
                ConfigValues.bool(file, path + ".movement", defaultEnabled),
                ConfigValues.bool(file, path + ".chat", defaultEnabled),
                ConfigValues.bool(file, path + ".commands", defaultEnabled),
                ConfigValues.bool(file, path + ".inventory-click", defaultEnabled),
                ConfigValues.bool(file, path + ".item-drop", defaultEnabled),
                ConfigValues.bool(file, path + ".item-pickup", defaultEnabled),
                ConfigValues.bool(file, path + ".block-place", defaultEnabled),
                ConfigValues.bool(file, path + ".block-break", defaultEnabled),
                ConfigValues.bool(file, path + ".damage", defaultEnabled),
                ConfigValues.bool(file, path + ".teleport", defaultEnabled),
                allowedCommands(file.get(path + ".allowed-commands", defaultAllowed), defaultAllowed)
        );
    }

    @NotNull
    private static RestrictionOptions restrictions(
            @NotNull ConfigurableFile file,
            @NotNull String path,
            @NotNull RestrictionOptions fallback
    ) {
        return new RestrictionOptions(
                ConfigValues.bool(file, path + ".movement", fallback.isMovement()),
                ConfigValues.bool(file, path + ".chat", fallback.isChat()),
                ConfigValues.bool(file, path + ".commands", fallback.isCommands()),
                ConfigValues.bool(file, path + ".inventory-click", fallback.isInventory()),
                ConfigValues.bool(file, path + ".item-drop", fallback.isItemDrop()),
                ConfigValues.bool(file, path + ".item-pickup", fallback.isItemPickup()),
                ConfigValues.bool(file, path + ".block-place", fallback.isBlockPlace()),
                ConfigValues.bool(file, path + ".block-break", fallback.isBlockBreak()),
                ConfigValues.bool(file, path + ".damage", fallback.isDamage()),
                ConfigValues.bool(file, path + ".teleport", fallback.isTeleport()),
                allowedCommands(file.get(path + ".allowed-commands", fallback.getAllowedCommands()), fallback.getAllowedCommands())
        );
    }

    @NotNull
    private static Set<String> allowedCommands(Object value, @NotNull Set<String> fallback) {
        Set<String> allowed = new HashSet<>();
        for (String command : stringSet(value)) {
            if (command == null || command.trim().isEmpty()) continue;
            allowed.add(clean(command));
        }

        return allowed.isEmpty() ? new HashSet<>(fallback) : allowed;
    }

    @NotNull
    private static SpawnOptions spawn(@NotNull ConfigurableFile file, @NotNull String path) {
        return new SpawnOptions(
                ConfigValues.bool(file, path + ".enabled", false),
                ConfigValues.nonBlank(file, path + ".world", ""),
                decimal(file, path + ".x", 0.0D),
                decimal(file, path + ".y", 64.0D),
                decimal(file, path + ".z", 0.0D),
                (float) decimal(file, path + ".yaw", 0.0D),
                (float) decimal(file, path + ".pitch", 0.0D)
        );
    }

    private static double decimal(ConfigurableFile file, String path, double defaultValue) {
        Object value = file.get(path, defaultValue);
        if (value instanceof Number) return ((Number) value).doubleValue();

        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    @NotNull
    private static Set<PotionEffect> effects(Object value) {
        Set<PotionEffect> result = new HashSet<>();
        for (String entry : stringSet(value)) {
            PotionEffect effect = effect(entry);
            if (effect != null) result.add(effect);
        }
        return result;
    }

    @Nullable
    private static PotionEffect effect(@NotNull String entry) {
        String[] parts = entry.trim().split("[:;,]", -1);
        if (parts.length == 0 || parts[0].trim().isEmpty()) return null;

        PotionEffectType type = PotionEffectType.getByName(parts[0].trim().toUpperCase(Locale.ROOT));
        if (type == null) return null;

        int amplifier = parts.length > 1 ? Math.max(0, integer(parts[1], 1) - 1) : 0;
        return new PotionEffect(type, Integer.MAX_VALUE, amplifier, true, false);
    }

    private static int integer(@NotNull String value, int defaultValue) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private static boolean hasAny(@NotNull ConfigurableFile file, @NotNull String path) {
        return file.get(path, null) != null;
    }

    @Getter
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    static final class RealmOptions {

        @NotNull
        private final SpawnOptions spawn;
        @NotNull
        private final RestrictionOptions restrictions;
        @NotNull
        private final Set<PotionEffect> effects;
    }

    @Getter
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    static final class SpawnOptions {

        private final boolean enabled;
        @NotNull
        private final String world;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;

        @NotNull
        static SpawnOptions disabled() {
            return new SpawnOptions(false, "", 0.0D, 64.0D, 0.0D, 0.0F, 0.0F);
        }

        @Nullable
        Location location(@NotNull PlayerHolder holder) {
            if (!enabled) return null;
            World targetWorld = world.trim().isEmpty() ? holder.world() : Bukkit.getWorld(world);
            return targetWorld == null ? null : new Location(targetWorld, x, y, z, yaw, pitch);
        }
    }

    @Getter
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    static final class RestrictionOptions {

        private final boolean movement;
        private final boolean chat;
        private final boolean commands;
        private final boolean inventory;
        private final boolean itemDrop;
        private final boolean itemPickup;
        private final boolean blockPlace;
        private final boolean blockBreak;
        private final boolean damage;
        private final boolean teleport;
        @NotNull
        private final Set<String> allowedCommands;

        @NotNull
        static RestrictionOptions auth(@NotNull Set<String> allowedCommands) {
            return new RestrictionOptions(true, true, true, true, true, true, true, true, true, true, allowedCommands);
        }

        @NotNull
        static RestrictionOptions open(@NotNull Set<String> allowedCommands) {
            return new RestrictionOptions(false, false, false, false, false, false, false, false, false, false, allowedCommands);
        }

        @NotNull
        static RestrictionOptions limbo(@NotNull Set<String> allowedCommands) {
            return new RestrictionOptions(true, false, false, true, true, true, true, true, true, true, allowedCommands);
        }

        boolean isCommandAllowed(@NotNull String command) {
            return allowedCommands.contains(clean(command));
        }
    }

    interface PlayerHolder {
        @NotNull
        World world();
    }
}
