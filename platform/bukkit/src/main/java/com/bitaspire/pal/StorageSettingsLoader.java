package com.bitaspire.pal;

import com.bitaspire.pal.storage.StorageType;
import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;

/** Loads {@link StorageSettings} from storage.yml. The data lives in core. */
@UtilityClass
class StorageSettingsLoader {

    @NotNull
    StorageSettings load(@NotNull PALPlugin plugin) throws IOException {
        ConfigurableFile file = new ConfigurableFile(plugin, "storage");
        file.saveDefaults();

        StorageType type = StorageType.from(ConfigValues.string(file, "storage.type", "SQLITE"));
        return new StorageSettings(
                type,
                StorageSettings.sanitizePrefix(ConfigValues.string(file, "storage.table-prefix", "pal_")),
                resolve(plugin, ConfigValues.string(file, "storage.sqlite.file", "plugins/PAL/database.db")),
                ConfigValues.string(file, "storage.remote.host", "localhost"),
                ConfigValues.integer(file, "storage.remote.port", StorageSettings.defaultPort(type), 1),
                ConfigValues.string(file, "storage.remote.database", "pal"),
                ConfigValues.string(file, "storage.remote.username", "username"),
                ConfigValues.string(file, "storage.remote.password", "password"),
                ConfigValues.bool(file, "storage.remote.ssl", true)
        );
    }

    private File resolve(@NotNull Plugin plugin, @NotNull String path) {
        File file = new File(path);
        return file.isAbsolute() ? file : new File(plugin.getServer().getWorldContainer(), path);
    }



}
