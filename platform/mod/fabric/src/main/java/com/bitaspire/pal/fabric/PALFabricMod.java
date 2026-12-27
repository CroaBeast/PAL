package com.bitaspire.pal.fabric;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.fabric.net.FabricForwarding;
import com.bitaspire.pal.fabric.net.FabricTransport;
import com.bitaspire.pal.fabric.command.PALCommands;
import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingMode;
import com.bitaspire.pal.mod.forwarding.ForwardingOptions;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.mod.metrics.ModMetrics;
import lombok.Getter;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
//? if >=1.19 {
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
//?} else {
/*import net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback;
*///?}
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Optional;
import java.util.logging.Logger;

public final class PALFabricMod implements DedicatedServerModInitializer {

    public static final String ID = "pal";

    private static final Logger LOGGER = Logger.getLogger("PAL");

    @Getter
    @Nullable
    private static PALModHost host;
    @Nullable
    private static ModMetrics metrics;

    @Override
    public void onInitializeServer() {
        // Payload types belong to mod initialization, not to server start.
        FabricTransport.declare();

        ServerLifecycleEvents.SERVER_STARTING.register(PALFabricMod::onServerStarting);
        ServerLifecycleEvents.SERVER_STOPPING.register(PALFabricMod::onServerStopping);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> join(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> quit(handler.player));

        //? if >=1.19 {
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) -> PALCommands.register(dispatcher, PALFabricMod::getHost));
        //?} else {
        /*CommandRegistrationCallback.EVENT.register(
                (dispatcher, dedicated) -> PALCommands.register(dispatcher, PALFabricMod::getHost));
        *///?}
    }

    private static void onServerStarting(MinecraftServer server) {
        // config/pal, next to every other mod's config, same as the Forge build.
        File dataFolder = FabricLoader.getInstance().getConfigDir().resolve("pal").toFile();

        host = new PALModHost(dataFolder, Platform.FABRIC);
        host.setModVersion(version());
        if (!host.start()) {
            LOGGER.severe("PAL could not start. Players will fall back to plain offline login.");
            host = null;
            return;
        }

        host.bindTransport(new FabricTransport(() -> server));

        FabricPlayers players = new FabricPlayers(() -> server);
        PALGate.bind(players);
        host.bindPlayers(players, server::usesAuthentication);

        ForwardingOptions forwarding = host.loadForwardingOptions();
        ForwardingRegistry.enableLegacy(forwarding.getMode() == ForwardingMode.LEGACY);
        if (forwarding.getMode() == ForwardingMode.VELOCITY_MODERN) {
            if (forwarding.hasUsableSecret()) {
                FabricForwarding.enable(forwarding.getSecret());
                LOGGER.info("PAL is answering Velocity's modern forwarding handshake on velocity:player_info.");
            } else {
                LOGGER.warning("forwarding.mode=VELOCITY_MODERN but forwarding.secret is unset. PAL will not answer Velocity's handshake.");
            }
        } else if (forwarding.getMode() == ForwardingMode.LEGACY) {
            LOGGER.info("PAL is reading BungeeCord/Velocity-legacy forwarding from the handshake.");
        }

        metrics = startMetrics(server, dataFolder);
    }

    private static void onServerStopping(MinecraftServer server) {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }

        if (host == null) return;

        host.stop();
        host = null;
        PALGate.bind(null);
    }

    /** Tells the proxy this is a Fabric server, and starts the pre-auth clock. */
    private static void join(net.minecraft.server.level.ServerPlayer player) {
        if (host == null) return;

        host.getProxyMessages().announce(player.getUUID());

        String name = PALCommands.name(player);
        Optional<ForwardedIdentity> forwarded = ForwardingRegistry.take(name);
        if (forwarded.isPresent()) {
            ForwardedIdentity identity = forwarded.get();
            host.getGuard().join(player.getUUID(), name,
                    identity.getAddress(), identity.isOnlineMode(), identity.getUniqueId());
        } else {
            host.getGuard().join(player.getUUID(), name);
        }
    }

    private static void quit(net.minecraft.server.level.ServerPlayer player) {
        if (host == null) return;

        host.getProxyMessages().forget(player.getUUID());
        host.getGuard().quit(player.getUUID());
    }

    @NotNull
    private static String version() {
        return FabricLoader.getInstance().getModContainer(ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }

    @Nullable
    private static ModMetrics startMetrics(MinecraftServer server, File dataFolder) {
        try {
            return new ModMetrics(dataFolder, 33120, version(),
                    server::getPlayerCount, server::usesAuthentication, server::getServerVersion, LOGGER);
        } catch (IOException exception) {
            LOGGER.warning("Could not start bStats metrics: " + exception.getMessage());
            return null;
        }
    }
}
