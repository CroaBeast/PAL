package com.bitaspire.pal;

import com.bitaspire.pal.bridge.BridgeService;
import lombok.experimental.UtilityClass;
import me.croabeast.file.ConfigurableFile;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Loads {@link BridgeOptions} from bridge.yml. The data lives in core. */
@UtilityClass
class BridgeOptionsLoader {

    @NotNull
    BridgeOptions load(@NotNull PALPlugin plugin) {
        try {
            ConfigurableFile file = new ConfigurableFile(plugin, "bridge");
            file.saveDefaults();

            boolean enabled = ConfigValues.bool(file, "bridge.enabled", false);
            return new BridgeOptions(
                    enabled,
                    enabled ? BridgeService.Mode.from(ConfigValues.string(file, "bridge.mode", "DATABASE")) : BridgeService.Mode.DISABLED,
                    ConfigValues.integer(file, "bridge.net.servers", ConfigValues.integer(file, "bridge.network.servers", 1)),
                    ConfigValues.bool(file, "bridge.advice.sqlite", true),
                    ConfigValues.integer(file, "bridge.advice.sqlite-cap", 4),
                    ConfigValues.string(file, "bridge.net.auth", "auth"),
                    ConfigValues.bool(file, "bridge.sec.require", ConfigValues.bool(file, "bridge.sec.require-secret", true)),
                    ConfigValues.string(file, "bridge.sec.secret", "change-me"),
                    ConfigValues.string(file, "bridge.redis.uri", "redis://localhost:6379/0"),
                    ConfigValues.string(file, "bridge.redis.prefix", "pal:"),
                    ConfigValues.string(file, "bridge.redis.channel", "pal:auth"),
                    ConfigValues.bool(file, "bridge.backend.guard", false),
                    strings(file.get("bridge.backend.proxy-ips", Arrays.asList("127.0.0.1", "::1")))
            );
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not load bridge.yml: " + exception.getMessage());
            return BridgeOptions.defaults();
        }
    }




    private Set<String> strings(Object value) {
        Set<String> result = new HashSet<>();
        if (value instanceof Collection) {
            for (Object entry : (Collection<?>) value)
                if (entry != null) result.add(String.valueOf(entry).toLowerCase(Locale.ROOT));
        }
        return result;
    }
}
