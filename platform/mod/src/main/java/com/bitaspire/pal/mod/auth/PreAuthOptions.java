package com.bitaspire.pal.mod.auth;

import com.bitaspire.pal.wire.Realm;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The pre-auth half of {@code pre-auth.properties}: what an unauthenticated player may do, per
 * realm, and how long they have to log in.
 *
 * <p>Realms come from the proxy over {@code pal:realm}. A standalone server never hears
 * from one and stays on {@code auth} until the player authenticates, which is exactly the
 * behaviour a single server wants.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreAuthOptions {

    private final int timeoutSeconds;
    private final boolean kickOnTimeout;

    @NotNull
    private final Realm defaultRealm;

    @NotNull
    private final Map<Realm, RealmProfile> realms;

    /** Every effect id any realm manages, so switching realms can clear the previous ones. */
    @NotNull
    private final Set<String> managedEffects;

    /** Reads one key, falling back when it is absent or blank. */
    public interface Lookup {

        @NotNull
        String get(@NotNull String key, @NotNull String fallback);
    }

    @NotNull
    public static PreAuthOptions load(@NotNull Lookup lookup) {
        Map<Realm, RealmProfile> realms = new EnumMap<>(Realm.class);
        realms.put(Realm.AUTH, realm(lookup, "auth", authRestrictions()));
        realms.put(Realm.LOBBY, realm(lookup, "lobby", EnumSet.noneOf(Restriction.class)));
        realms.put(Realm.LIMBO, realm(lookup, "limbo", limboRestrictions()));

        Set<String> managed = new HashSet<>();
        for (RealmProfile profile : realms.values()) {
            for (RealmEffect effect : profile.getEffects()) managed.add(effect.getId());
        }

        return new PreAuthOptions(
                integer(lookup, "pre-auth.timeout-seconds", 90),
                bool(lookup, "pre-auth.kick-on-timeout", true),
                Realm.from(lookup.get("pre-auth.default-realm", "AUTO"), Realm.AUTO),
                realms,
                Collections.unmodifiableSet(managed));
    }

    @NotNull
    public static PreAuthOptions defaults() {
        return load(new Lookup() {
            @NotNull
            @Override
            public String get(@NotNull String key, @NotNull String fallback) {
                return fallback;
            }
        });
    }

    @NotNull
    public RealmProfile realm(@NotNull Realm realm) {
        RealmProfile profile = realms.get(realm);
        return profile == null ? realms.get(Realm.AUTH) : profile;
    }

    @NotNull
    private static Set<Restriction> authRestrictions() {
        return EnumSet.allOf(Restriction.class);
    }

    /** Limbo is a holding server: they can talk and run commands, but not play. */
    @NotNull
    private static Set<Restriction> limboRestrictions() {
        Set<Restriction> restrictions = EnumSet.allOf(Restriction.class);
        restrictions.remove(Restriction.CHAT);
        restrictions.remove(Restriction.COMMANDS);
        return restrictions;
    }

    @NotNull
    private static RealmProfile realm(
            @NotNull Lookup lookup,
            @NotNull String name,
            @NotNull Set<Restriction> fallback
    ) {
        String root = "pre-auth." + name;

        Set<Restriction> restrictions = EnumSet.noneOf(Restriction.class);
        for (Restriction restriction : Restriction.values()) {
            if (bool(lookup, root + ".restrict." + restriction.getKey(), fallback.contains(restriction)))
                restrictions.add(restriction);
        }

        return RealmProfile.of(
                restrictions,
                commands(lookup.get(root + ".allowed-commands", defaultCommands())),
                spawn(lookup, root + ".spawn"),
                effects(lookup.get(root + ".effects", "")));
    }

    @NotNull
    private static RealmSpawn spawn(@NotNull Lookup lookup, @NotNull String root) {
        return RealmSpawn.of(
                bool(lookup, root + ".enabled", false),
                lookup.get(root + ".world", ""),
                decimal(lookup, root + ".x", 0.0D),
                decimal(lookup, root + ".y", 64.0D),
                decimal(lookup, root + ".z", 0.0D),
                (float) decimal(lookup, root + ".yaw", 0.0D),
                (float) decimal(lookup, root + ".pitch", 0.0D));
    }

    @NotNull
    private static String defaultCommands() {
        // 2fa belongs here: answering a login challenge happens before authentication, so
        // refusing it would lock out every account that turned two-factor on.
        return "login,l,register,reg,logout,premium,2fa";
    }

    @NotNull
    private static Set<String> commands(@NotNull String value) {
        Set<String> commands = new HashSet<>();
        for (String part : value.split(",")) {
            String command = RealmProfile.clean(part);
            if (!command.isEmpty()) commands.add(command);
        }

        if (commands.isEmpty()) {
            commands.addAll(Arrays.asList(defaultCommands().split(",")));
        }
        return commands;
    }

    @NotNull
    private static Collection<RealmEffect> effects(@NotNull String value) {
        List<RealmEffect> effects = new ArrayList<>();
        for (String part : value.split(",")) {
            if (part.trim().isEmpty()) continue;

            RealmEffect effect = RealmEffect.parse(part);
            if (effect != null) effects.add(effect);
        }
        return effects;
    }

    private static int integer(@NotNull Lookup lookup, @NotNull String key, int fallback) {
        try {
            return Integer.parseInt(lookup.get(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double decimal(@NotNull Lookup lookup, @NotNull String key, double fallback) {
        try {
            return Double.parseDouble(lookup.get(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static boolean bool(@NotNull Lookup lookup, @NotNull String key, boolean fallback) {
        String value = lookup.get(key, String.valueOf(fallback)).trim().toLowerCase(Locale.ROOT);

        if ("true".equals(value) || "yes".equals(value)) return true;
        if ("false".equals(value) || "no".equals(value)) return false;
        return fallback;
    }
}
