package com.bitaspire.pal;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

final class MessageServiceImpl {

    // Message roots renamed in past releases, kept readable so an outdated messages.yml
    // still resolves: new root -> old root.
    private static final Map<String, String> RENAMED_ROOTS = renamedRoots();

    private final PALPlugin plugin;
    private YamlConfiguration messages;
    private boolean renamedRootWarned = false;

    MessageServiceImpl(@NotNull PALPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) plugin.saveResource("messages.yml", false);
        messages = YamlConfiguration.loadConfiguration(file);
        renamedRootWarned = false;
    }

    boolean send(@NotNull CommandSender sender, @NotNull String key) {
        sender.sendMessage(get(key));
        return true;
    }

    boolean send(@NotNull CommandSender sender, @NotNull String key, @NotNull Map<String, ?> placeholders) {
        sender.sendMessage(get(key, placeholders));
        return true;
    }

    @NotNull
    String get(@NotNull String key) {
        return get(key, Collections.emptyMap());
    }

    @NotNull
    String get(@NotNull String key, @NotNull Map<String, ?> placeholders) {
        return format(resolve(key), placeholders);
    }

    @NotNull
    String raw(@Nullable String message) {
        return format(message == null ? "" : message, Collections.emptyMap());
    }

    @NotNull
    String raw(@Nullable String message, @NotNull Map<String, ?> placeholders) {
        return format(message == null ? "" : message, placeholders);
    }

    @NotNull
    private String resolve(@NotNull String key) {
        if (messages != null && messages.isString(key)) return messages.getString(key, key);

        String legacy = renamedKey(key);
        if (legacy != null && messages != null && messages.isString(legacy)) {
            warnRenamedRoot(legacy, key);
            return messages.getString(legacy, key);
        }

        return key.indexOf(' ') < 0 && key.indexOf('&') < 0 && key.indexOf('<') < 0 ? "<P> &cMissing message: &f" + key : key;
    }

    @Nullable
    private String renamedKey(@NotNull String key) {
        int separator = key.indexOf('.');
        if (separator < 1) return null;

        String legacyRoot = RENAMED_ROOTS.get(key.substring(0, separator));
        return legacyRoot == null ? null : legacyRoot + key.substring(separator);
    }

    private void warnRenamedRoot(@NotNull String legacy, @NotNull String key) {
        if (renamedRootWarned) return;

        renamedRootWarned = true;
        plugin.getLogger().warning(
                "messages.yml still defines the old '" + legacy.substring(0, legacy.indexOf('.')) +
                        "' section; it is being read as '" + key.substring(0, key.indexOf('.')) +
                        "'. Rename that section to keep it working in future releases.");
    }

    @NotNull
    private static Map<String, String> renamedRoots() {
        Map<String, String> roots = new LinkedHashMap<>();
        roots.put("offline", "cracked");
        return Collections.unmodifiableMap(roots);
    }

    @NotNull
    private String format(@NotNull String message, @NotNull Map<String, ?> placeholders) {
        String value = message
                .replace(plugin.getConfiguration().getPrefixKey(), plugin.getConfiguration().getPrefix())
                .replace("<n>", "\n");

        for (Map.Entry<String, ?> entry : placeholders.entrySet()) {
            value = value.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }

        return ChatColor.translateAlternateColorCodes('&', value);
    }
}
