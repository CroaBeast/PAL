package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Reading a value out of a YAML file without trusting its type.
 *
 * <p>Bukkit hands back whatever the snakeyaml parser made of the line, so a boolean can
 * arrive as a String and a number as anything at all. Every loader used to carry its own
 * copy of these three, which is how {@link #integer} ended up with two different floors.
 */
@UtilityClass
class ConfigValues {

    boolean bool(ConfigurableFile file, String path, boolean defaultValue) {
        Object value = file.get(path, defaultValue);
        return value instanceof Boolean ? (Boolean) value : Boolean.parseBoolean(String.valueOf(value));
    }

    String string(ConfigurableFile file, String path, String defaultValue) {
        Object value = file.get(path, defaultValue);
        return value == null ? defaultValue : String.valueOf(value);
    }

    /** As {@link #string}, but a key present and blank counts as absent. */
    String nonBlank(ConfigurableFile file, String path, String defaultValue) {
        Object value = file.get(path, defaultValue);
        return value == null || String.valueOf(value).trim().isEmpty()
                ? defaultValue
                : String.valueOf(value);
    }

    /** A section reads through Bukkit rather than the file wrapper, but blank still counts as absent. */
    String nonBlank(ConfigurationSection section, String path, String fallback) {
        String value = section.getString(path);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    int integer(ConfigurableFile file, String path, int defaultValue) {
        return integer(file, path, defaultValue, 0);
    }

    /** @param minimum the floor a configured value is clamped to; the default is returned unclamped */
    int integer(ConfigurableFile file, String path, int defaultValue, int minimum) {
        Object value = file.get(path, defaultValue);
        if (value instanceof Number) return Math.max(minimum, ((Number) value).intValue());

        try {
            return Math.max(minimum, Integer.parseInt(String.valueOf(value)));
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }
}
