package com.bitaspire.pal;

import com.bitaspire.pal.storage.JdbcDriver;
import com.bitaspire.pal.storage.StorageType;
import lombok.experimental.UtilityClass;
import me.croabeast.common.DependencyLoader;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.sql.SQLException;
import java.util.EnumSet;
import java.util.Set;

/**
 * Resolves JDBC drivers at runtime instead of shipping them inside the plugin jar.
 * <p>
 * Spigot 1.16.5+ downloads them through the {@code libraries} entry in plugin.yml; older
 * servers ignore that entry, so the driver is fetched here through Takion's dependency
 * loader, which injects the jar into this plugin's class loader.
 * <p>
 * Which driver and which coordinates live in {@link JdbcDriver}, shared with the proxy.
 */
@UtilityClass
class StorageDrivers {

    private final Set<StorageType> RESOLVED = EnumSet.noneOf(StorageType.class);

    void resolve(@NotNull Plugin plugin, @NotNull StorageType type) throws SQLException {
        if (RESOLVED.contains(type)) return;

        // CUSTOM has no driver here: the provider brings its own.
        JdbcDriver driver = JdbcDriver.from(type.name());
        if (driver == null) return;

        if (driver.isRegistered()) {
            RESOLVED.add(type);
            return;
        }

        boolean downloaded = DependencyLoader
                .fromFolder(plugin.getDataFolder(), "drivers")
                .load(driver.getGroupId(), driver.getArtifactId(), driver.getVersion());

        if (!downloaded || !driver.isRegistered())
            throw new SQLException(
                    "Could not load the " + type + " driver (" + driver.getDriverClass() + "). Add " +
                    driver.getCoordinates() +
                    " to the server class path manually if this server has no internet access."
            );

        RESOLVED.add(type);
    }
}
