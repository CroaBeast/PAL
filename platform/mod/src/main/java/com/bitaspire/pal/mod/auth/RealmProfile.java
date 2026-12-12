package com.bitaspire.pal.mod.auth;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** What one realm does to a player: what it takes away, where it puts them, what it applies. */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class RealmProfile {

    @NotNull
    private final Set<Restriction> restrictions;

    @NotNull
    private final Set<String> allowedCommands;

    @NotNull
    private final RealmSpawn spawn;

    @NotNull
    private final Collection<RealmEffect> effects;

    @NotNull
    public static RealmProfile of(
            @NotNull Set<Restriction> restrictions,
            @NotNull Set<String> allowedCommands,
            @NotNull RealmSpawn spawn,
            @NotNull Collection<RealmEffect> effects
    ) {
        return new RealmProfile(
                restrictions.isEmpty() ? EnumSet.noneOf(Restriction.class) : EnumSet.copyOf(restrictions),
                Collections.unmodifiableSet(new HashSet<>(allowedCommands)),
                spawn,
                Collections.unmodifiableCollection(effects));
    }

    public boolean restricts(@NotNull Restriction restriction) {
        return restrictions.contains(restriction);
    }

    /**
     * Namespace and arguments are stripped first, so {@code /minecraft:login secret} is the
     * same command as {@code login}.
     */
    public boolean allows(@NotNull String command) {
        return allowedCommands.contains(clean(command));
    }

    @NotNull
    static String clean(@NotNull String command) {
        String value = command.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("/")) value = value.substring(1);

        int space = value.indexOf(' ');
        if (space >= 0) value = value.substring(0, space);

        int namespace = value.indexOf(':');
        return namespace >= 0 ? value.substring(namespace + 1) : value;
    }
}
