package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.jetbrains.annotations.NotNull;

/** Loads {@link SessionOptions} from security.yml. The data lives in core. */
@UtilityClass
class SessionOptionsLoader {

    @NotNull
    SessionOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "security");
            file.saveDefaults();

            return new SessionOptions(
                    ConfigValues.bool(file, "auth.sessions.enabled", true),
                    ConfigValues.integer(file, "auth.sessions.duration-minutes", 30),
                    ConfigValues.bool(file, "auth.sessions.bind-ip", true),
                    ConfigValues.bool(file, "auth.sessions.bind-username", true)
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load session options: " + exception.getMessage());
            return SessionOptions.defaults();
        }
    }


}
