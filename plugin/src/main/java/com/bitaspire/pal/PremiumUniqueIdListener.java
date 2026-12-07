package com.bitaspire.pal;

import com.bitaspire.pal.account.AccountUniqueIds;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.event.PALUniqueIdMigrateEvent;
import com.bitaspire.pal.protocol.ProtocolIdentity;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Lets a player verified by PAL Native join with the Mojang UUID, through Paper's profile API.
 * Spigot has no way to change the login UUID without NMS, so there the offline UUID stays.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class PremiumUniqueIdListener implements Listener {

    private static final String[] PLAYER_FILES = {"playerdata/%s.dat", "stats/%s.json", "advancements/%s.json"};

    private static Method createProfile;
    private static Method setProperty;
    private static Constructor<?> newProperty;
    private static Method setPlayerProfile;

    static {
        try {
            Class<?> profile = Class.forName("com.destroystokyo.paper.profile.PlayerProfile");
            Class<?> property = Class.forName("com.destroystokyo.paper.profile.ProfileProperty");
            createProfile = Bukkit.class.getMethod("createProfile", UUID.class, String.class);
            setProperty = profile.getMethod("setProperty", property);
            newProperty = property.getConstructor(String.class, String.class, String.class);
            setPlayerProfile = AsyncPlayerPreLoginEvent.class.getMethod("setPlayerProfile", profile);
        } catch (ReflectiveOperationException ignored) {
            // Spigot: setPlayerProfile stays null.
        }
    }

    private final PALApi api;
    private final ProtocolServiceImpl protocol;

    static boolean isSupported() {
        return setPlayerProfile != null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (!isSupported() || event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        if (!((PremiumServiceImpl) api.getPremiumService()).options().isUsePremiumUuid()) return;

        ProtocolIdentity identity = protocol.findVerified(event.getName());
        if (identity == null) return;

        try {
            // Profile first: the migrate event moves third-party data, so nothing that can fail should follow it.
            Object profile = createProfile.invoke(null, identity.getUniqueId(), identity.getName());
            if (identity.getTextures() != null) setProperty.invoke(profile,
                    newProperty.newInstance("textures", identity.getTextures(), identity.getTexturesSignature()));

            migrate(event.getName(), identity.getUniqueId());
            setPlayerProfile.invoke(event, profile);
        } catch (Exception exception) {
            // Joining under the premium UUID without the migrated data would look like a wipe.
            api.getPlugin().getLogger().warning("Could not switch " + event.getName()
                    + " to the premium UUID, keeping the offline UUID for this login: " + exception);
        }
    }

    /**
     * Copies the vanilla data of the offline UUID of the name stored on the account, which is
     * the name the player last played under before a rename.
     */
    private void migrate(@NotNull String name, @NotNull UUID premium) throws IOException {
        String stored = api.getAccountService().findById(premium).toCompletableFuture().join()
                .map(PALAccount::getName)
                .orElse(name);

        UUID offline = AccountUniqueIds.offline(stored);
        if (copyPlayerData(Bukkit.getWorlds().get(0).getWorldFolder().toPath(), offline, premium) == 0) return;

        api.getPlugin().getLogger().info("Copied the vanilla data of " + name + " from offline UUID "
                + offline + " to premium UUID " + premium + ".");
        Bukkit.getPluginManager().callEvent(new PALUniqueIdMigrateEvent(name, offline, premium));
    }

    /**
     * Copies each player file of {@code from} that {@code to} does not have yet. Never
     * overwrites or deletes anything.
     */
    static int copyPlayerData(@NotNull Path world, @NotNull UUID from, @NotNull UUID to) throws IOException {
        int copied = 0;

        for (String file : PLAYER_FILES) {
            Path source = world.resolve(String.format(file, from));
            Path target = world.resolve(String.format(file, to));
            if (Files.exists(target) || !Files.isRegularFile(source)) continue;

            Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
            copied++;
        }

        return copied;
    }
}
