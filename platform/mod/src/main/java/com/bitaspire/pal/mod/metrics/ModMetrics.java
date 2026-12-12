package com.bitaspire.pal.mod.metrics;

import org.bstats.MetricsBase;
import org.bstats.charts.CustomChart;
import org.bstats.config.MetricsConfig;
import org.bstats.json.JsonObjectBuilder;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * bStats for modded servers.
 *
 * <p>bStats ships no Forge, Fabric or NeoForge module, only {@code bstats-base}, so the
 * platform wiring is done here once and reused by every loader. The values Minecraft owns
 * (player count, online mode, version) arrive as suppliers because this module is built
 * without Minecraft on the classpath.
 *
 * <p>Data is reported under the {@code server-implementation} platform, which is what
 * bStats uses for servers that are neither Bukkit, BungeeCord, Velocity nor Sponge.
 */
public final class ModMetrics {

    private static final String PLATFORM = "server-implementation";

    private final MetricsBase base;

    public ModMetrics(
            @NotNull File dataFolder,
            int serviceId,
            @NotNull String modVersion,
            @NotNull IntSupplier playerCount,
            @NotNull BooleanSupplier onlineMode,
            @NotNull Supplier<String> minecraftVersion,
            @NotNull Logger logger) throws IOException {

        MetricsConfig config = new MetricsConfig(new File(dataFolder, "bStats/config.txt"), true);

        this.base = new MetricsBase(
                PLATFORM,
                config.getServerUUID(),
                serviceId,
                config.isEnabled(),
                builder -> {
                    builder.appendField("playerAmount", playerCount.getAsInt());
                    builder.appendField("onlineMode", onlineMode.getAsBoolean() ? 1 : 0);
                    builder.appendField("minecraftVersion", minecraftVersion.get());
                    builder.appendField("javaVersion", System.getProperty("java.version"));
                    builder.appendField("osName", System.getProperty("os.name"));
                    builder.appendField("osArch", System.getProperty("os.arch"));
                    builder.appendField("osVersion", System.getProperty("os.version"));
                    builder.appendField("coreCount", Runtime.getRuntime().availableProcessors());
                },
                (JsonObjectBuilder builder) -> builder.appendField("pluginVersion", modVersion),
                Runnable::run,
                () -> true,
                (message, error) -> logger.log(Level.WARNING, message, error),
                logger::info,
                config.isLogErrorsEnabled(),
                config.isLogSentDataEnabled(),
                config.isLogResponseStatusTextEnabled(),
                // The jar ships bstats-base as a nested library and does not relocate it,
                // so the relocation guard would abort every startup.
                true);
    }

    public void addCustomChart(@NotNull CustomChart chart) {
        base.addCustomChart(chart);
    }

    public void shutdown() {
        base.shutdown();
    }
}
