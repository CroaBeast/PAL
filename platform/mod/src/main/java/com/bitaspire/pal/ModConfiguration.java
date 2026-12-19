package com.bitaspire.pal;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/**
 * The {@code options.*} and {@code messages.*} block of {@code config.properties}, which is
 * the modded equivalent of the Bukkit {@code config.yml} that backs
 * {@code BukkitConfiguration}.
 *
 * <p>Every loader shares this: Forge, NeoForge, Fabric and Sponge all read the same file
 * through {@link ModConfig}. Before this existed the values were compiled in, so none of
 * them could be edited on a modded server.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
final class ModConfiguration implements Configuration {

    private final boolean updateCheckEnabled;
    private final boolean coloredConsole;
    private final boolean showPrefix;
    private final boolean overrideOp;

    @NotNull
    private final String prefixKey;

    @NotNull
    private final String prefix;

    @NotNull
    private final String centerPrefix;

    @NotNull
    private final String lineSeparator;
}
