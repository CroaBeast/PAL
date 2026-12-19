package com.bitaspire.pal.mod;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * The defaults PAL ships for modded servers, and the copy an owner edits.
 *
 * <p>The same shape Bukkit gets from {@code saveResource}: the file lives in
 * {@code src/main/resources/pal/}, is copied into the data folder the first time the
 * server starts, and whatever the owner did not touch keeps answering from the shipped
 * copy. That last part matters on an update: a key added in a new release applies without
 * anyone having to delete their file.
 *
 * <p>Plain properties rather than YAML on purpose. This module is built without Minecraft,
 * without Bukkit and without TakionLib, and every loader ships a different config library;
 * a properties file needs none of them.
 */
public final class PropertiesFile {

    /**
     * Inside a {@code pal/} folder, never at the jar root. A mod jar shares its class
     * loader with every other mod on the server, so a root {@code messages.properties}
     * would be a coin flip between PAL's file and somebody else's.
     */
    private static final String FOLDER = "/pal/";

    private PropertiesFile() {
    }

    /** The shipped copy, with nothing from the data folder on top. Also what tests read. */
    @NotNull
    public static Properties defaults(@NotNull String fileName, @NotNull Logger logger) {
        Properties defaults = new Properties();

        try (InputStream stream = PropertiesFile.class.getResourceAsStream(FOLDER + fileName)) {
            if (stream == null) {
                logger.warning("PAL ships no " + fileName + " inside its own jar; using built-in fallbacks.");
                return defaults;
            }

            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                defaults.load(reader);
            }
        } catch (IOException exception) {
            logger.warning("Could not read the bundled " + fileName + ": " + exception.getMessage());
        }

        return defaults;
    }

    @NotNull
    public static Properties load(@NotNull File dataFolder, @NotNull String fileName, @NotNull Logger logger) {
        Properties values = new Properties(defaults(fileName, logger));
        File file = new File(dataFolder, fileName);

        try {
            ensureFolder(dataFolder, logger);

            if (!file.exists()) save(file, fileName, logger);

            if (file.exists()) loadInto(values, file);
        } catch (IOException exception) {
            // Running on defaults is survivable; refusing to start over a config file is not.
            logger.warning("Could not read " + fileName + ", falling back to defaults: " + exception.getMessage());
        }

        return values;
    }

    /**
     * Loads several default files as one view. An existing legacy file is read before any
     * already-existing split file, so a server owner can migrate one section at a time.
     */
    @NotNull
    public static Properties loadLayered(@NotNull File dataFolder, @NotNull String legacyFileName,
                                         @NotNull String[] fileNames, @NotNull Logger logger) {
        Properties values = new Properties();

        for (String fileName : fileNames)
            values.putAll(defaults(fileName, logger));

        try {
            ensureFolder(dataFolder, logger);

            File legacy = new File(dataFolder, legacyFileName);
            if (legacy.exists()) loadInto(values, legacy);

            for (String fileName : fileNames) {
                File file = new File(dataFolder, fileName);
                boolean existed = file.exists();
                if (!existed) save(file, fileName, logger);
                if (existed) loadInto(values, file);
            }
        } catch (IOException exception) {
            logger.warning("Could not read PAL mod configuration, falling back to defaults: " + exception.getMessage());
        }

        return values;
    }

    private static void ensureFolder(@NotNull File dataFolder, @NotNull Logger logger) {
        if (!dataFolder.exists() && !dataFolder.mkdirs())
            logger.warning("Could not create PAL data folder: " + dataFolder.getAbsolutePath());
    }

    private static void loadInto(@NotNull Properties values, @NotNull File file) throws IOException {
        try (InputStream stream = Files.newInputStream(file.toPath());
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            values.load(reader);
        }
    }

    /** Copies the bundled file rather than writing keys back, so the comments survive. */
    private static void save(@NotNull File file, @NotNull String fileName, @NotNull Logger logger) throws IOException {
        try (InputStream stream = PropertiesFile.class.getResourceAsStream(FOLDER + fileName)) {
            if (stream == null) return;
            Files.copy(stream, file.toPath());
        }

        logger.info("Wrote a default " + fileName + " in " + file.getParent() + ".");
    }
}
