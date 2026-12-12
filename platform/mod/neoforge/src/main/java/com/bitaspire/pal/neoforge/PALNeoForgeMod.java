package com.bitaspire.pal.neoforge;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingMode;
import com.bitaspire.pal.mod.forwarding.ForwardingOptions;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.mod.metrics.ModMetrics;
import com.bitaspire.pal.neoforge.command.PALCommands;
import com.bitaspire.pal.neoforge.net.NeoForgeTransport;
import lombok.Getter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.logging.Logger;

@Mod(PALNeoForgeMod.ID)
public final class PALNeoForgeMod {

    public static final String ID = "pal";

    private static final Logger LOGGER = Logger.getLogger("PAL");

    @Nullable
    private static MinecraftServer server;

    // Built at mod load because payload types have to be declared there, long before a
    // server exists. It only starts routing once the host binds it.
    private static final NeoForgeTransport TRANSPORT =
            new NeoForgeTransport(() -> server);
    @Getter
    @Nullable
    private static PALModHost host;
    @Nullable
    private static ModMetrics metrics;

    public PALNeoForgeMod(IEventBus modBus) {
        modBus.addListener(PALNeoForgeMod::onRegisterPayloads);
        NeoForge.EVENT_BUS.register(this);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        TRANSPORT.declare(event.registrar("1"));
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        server = event.getServer();
        // getServerDirectory() returns a Path from 1.21 and a File before it.
        //? if >=1.21 {
        File dataFolder = event.getServer().getServerDirectory().resolve("config/pal").toFile();
        //?} else {
        /*File dataFolder = new File(event.getServer().getServerDirectory(), "config/pal");
        *///?}

        host = new PALModHost(dataFolder, Platform.NEOFORGE);
        host.setModVersion(version());
        if (!host.start()) {
            LOGGER.severe("PAL could not start. Players will fall back to plain offline login.");
            host = null;
            return;
        }

        host.bindTransport(TRANSPORT);

        NeoForgePlayers players = new NeoForgePlayers(() -> server);
        PALGate.bind(players);
        host.bindPlayers(players, event.getServer()::usesAuthentication);

        ForwardingOptions forwarding = host.loadForwardingOptions();
        ForwardingRegistry.enableLegacy(forwarding.getMode() == ForwardingMode.LEGACY);
        if (forwarding.getMode() == ForwardingMode.LEGACY)
            LOGGER.info("PAL is reading BungeeCord/Velocity-legacy forwarding from the handshake.");
        else if (forwarding.getMode() == ForwardingMode.VELOCITY_MODERN)
            LOGGER.warning("forwarding.mode=VELOCITY_MODERN is not supported on NeoForge yet; only LEGACY is. PAL will not answer Velocity's handshake.");

        metrics = startMetrics(event.getServer(), dataFolder);
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
        if (host != null) {
            host.stop();
            host = null;
        }
        PALGate.bind(null);
        server = null;
    }

    /** Tells the proxy this is a NeoForge server, and starts the pre-auth clock. */
    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (host == null || !(event.getEntity() instanceof ServerPlayer)) return;

        host.getProxyMessages().announce(event.getEntity().getUUID());

        String name = PALCommands.name(event.getEntity());
        java.util.Optional<ForwardedIdentity> forwarded = ForwardingRegistry.take(name);
        if (forwarded.isPresent()) {
            ForwardedIdentity identity = forwarded.get();
            host.getGuard().join(event.getEntity().getUUID(), name,
                    identity.getAddress(), identity.isOnlineMode(), identity.getUniqueId());
        } else {
            host.getGuard().join(event.getEntity().getUUID(), name);
        }
    }

    @SubscribeEvent
    public void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (host == null) return;

        host.getProxyMessages().forget(event.getEntity().getUUID());
        host.getGuard().quit(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        PALCommands.register(event.getDispatcher(), PALNeoForgeMod::getHost);
    }

    @NotNull
    private static String version() {
        return ModList.get().getModContainerById(ID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("unknown");
    }

    @Nullable
    private static ModMetrics startMetrics(MinecraftServer running, File dataFolder) {
        try {
            return new ModMetrics(dataFolder, 33120, version(),
                    running::getPlayerCount, running::usesAuthentication, running::getServerVersion, LOGGER);
        } catch (IOException exception) {
            LOGGER.warning("Could not start bStats metrics: " + exception.getMessage());
            return null;
        }
    }
}
