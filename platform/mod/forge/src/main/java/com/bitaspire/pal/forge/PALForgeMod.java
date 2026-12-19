package com.bitaspire.pal.forge;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.forge.command.PALCommands;
import com.bitaspire.pal.forge.net.ForgeTransport;
import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingMode;
import com.bitaspire.pal.mod.forwarding.ForwardingOptions;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.mod.metrics.ModMetrics;
//? if >=1.18.2 {
import com.mojang.logging.LogUtils;
//?} else {
/*import org.slf4j.LoggerFactory;
*///?}
import lombok.Getter;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
//? if >=1.18.2 {
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
//?} else if >=1.17 {
/*import net.minecraftforge.fmlserverevents.FMLServerStartingEvent;
import net.minecraftforge.fmlserverevents.FMLServerStoppingEvent;
*///?} else {
/*import net.minecraftforge.fml.event.server.FMLServerStartingEvent;
import net.minecraftforge.fml.event.server.FMLServerStoppingEvent;
*///?}
import net.minecraftforge.event.entity.player.PlayerEvent;
// EventBus 7, in 1.21.11, moved the annotation into an api.listener package. The bus
// itself still takes an instance: MinecraftForge.EVENT_BUS is a migration helper from then on.
//? if >=1.21.11 {
/*import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
*///?} else {
import net.minecraftforge.eventbus.api.SubscribeEvent;
//?}
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;

@Mod(PALForgeMod.ID)
public final class PALForgeMod {

    public static final String ID = "pal";

    //? if >=1.18.2 {
    private static final Logger LOGGER = LogUtils.getLogger();
    //?} else {
    /*private static final Logger LOGGER = LoggerFactory.getLogger(PALForgeMod.class);
    *///?}

    @Nullable
    private static MinecraftServer server;

    // Built during mod construction because that is the only time Forge lets a network
    // channel be created; it starts routing once the host binds it.
    private static final ForgeTransport TRANSPORT = new ForgeTransport(() -> server);

    @Getter
    @Nullable
    private static PALModHost host;
    @Nullable
    private static ModMetrics metrics;

    public PALForgeMod() {
        MinecraftForge.EVENT_BUS.register(this);
        TRANSPORT.declare();
    }

    @SubscribeEvent
    //? if >=1.18.2 {
    public void onServerStarting(ServerStartingEvent event) {
    //?} else {
    /*public void onServerStarting(FMLServerStartingEvent event) {
    *///?}
        server = event.getServer();

        //? if >=1.21 {
        /*File dataFolder = event.getServer().getServerDirectory().resolve("config/pal").toFile();
        *///?} else {
        File dataFolder = new File(event.getServer().getServerDirectory(), "config/pal");
        //?}

        host = new PALModHost(dataFolder, Platform.FORGE);
        host.setModVersion(version());
        if (!host.start()) {
            LOGGER.error("PAL could not start. Players will fall back to plain offline login.");
            host = null;
            return;
        }

        MinecraftServer running = event.getServer();
        host.bindTransport(TRANSPORT);

        ForgePlayers players = new ForgePlayers(() -> running);
        PALGate.bind(players);
        host.bindPlayers(players, running::usesAuthentication);

        ForwardingOptions forwarding = host.loadForwardingOptions();
        ForwardingRegistry.enableLegacy(forwarding.getMode() == ForwardingMode.LEGACY);
        if (forwarding.getMode() == ForwardingMode.LEGACY)
            LOGGER.info("PAL is reading BungeeCord/Velocity-legacy forwarding from the handshake.");
        else if (forwarding.getMode() == ForwardingMode.VELOCITY_MODERN)
            LOGGER.warn("forwarding.mode=VELOCITY_MODERN is not supported on Forge yet; only LEGACY is. PAL will not answer Velocity's handshake.");

        metrics = startMetrics(running, dataFolder);
    }

    @SubscribeEvent
    //? if >=1.18.2 {
    public void onServerStopping(ServerStoppingEvent event) {
    //?} else {
    /*public void onServerStopping(FMLServerStoppingEvent event) {
    *///?}
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }

        if (host == null) return;

        host.stop();
        host = null;
        server = null;
        PALGate.bind(null);
    }

    private static String version() {
        // ModList lost its singleton in 26.1: the lookups are static now.
        //? if >=26.1 {
        /*return ModList.getModContainerById(ID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("unknown");
        *///?} else {
        return ModList.get().getModContainerById(ID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("unknown");
        //?}
    }

    @Nullable
    private static ModMetrics startMetrics(MinecraftServer server, File dataFolder) {
        try {
            return new ModMetrics(dataFolder, 33120, version(),
                    server::getPlayerCount, server::usesAuthentication, server::getServerVersion,
                    java.util.logging.Logger.getLogger("PAL"));
        } catch (IOException exception) {
            LOGGER.warn("Could not start bStats metrics: {}", exception.getMessage());
            return null;
        }
    }

    /** Tells the proxy this is a Forge server, and starts the pre-auth clock. */
    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (host == null) return;

        host.getProxyMessages().announce(event.getEntity().getUUID());

        String name = PALCommands.name((net.minecraft.world.entity.player.Player) event.getEntity());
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
        PALCommands.register(event.getDispatcher(), PALForgeMod::getHost);
    }
}
