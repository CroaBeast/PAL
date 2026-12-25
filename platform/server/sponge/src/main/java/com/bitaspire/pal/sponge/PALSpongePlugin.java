package com.bitaspire.pal.sponge;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.Platform;
import com.bitaspire.pal.mod.forwarding.ForwardedIdentity;
import com.bitaspire.pal.mod.forwarding.ForwardingMode;
import com.bitaspire.pal.mod.forwarding.ForwardingOptions;
import com.bitaspire.pal.mod.forwarding.ForwardingRegistry;
import com.bitaspire.pal.sponge.command.PALCommands;
import com.bitaspire.pal.sponge.compat.SpongeApi;
import com.bitaspire.pal.sponge.net.SpongeTransport;
import com.google.inject.Inject;
import lombok.Getter;
import org.apache.logging.log4j.Logger;
import org.bstats.sponge.Metrics;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.config.ConfigDir;
import org.spongepowered.api.event.Event;
import org.spongepowered.api.event.EventListenerRegistration;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;
import org.spongepowered.api.Server;
import org.spongepowered.plugin.PluginContainer;
import org.spongepowered.plugin.builtin.jvm.Plugin;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;

/**
 * PAL on Sponge.
 *
 * <p>The pre-auth gate is SpongeAPI events rather than packet mixins, because the API is a
 * coarser but far more stable surface than the packet handler. The premium gate is the
 * exception and is a mixin like the other three loaders: see {@code MATRIX.md} for why
 * this module builds against Minecraft and how Sponge is told to load it.
 */
@Plugin("pal")
public final class PALSpongePlugin {

    private final PluginContainer container;
    private final Path configDir;
    private final Metrics.Factory metricsFactory;
    // Sponge routes its own logging through log4j and does not pick up java.util.logging,
    // so PAL's startup lines only reach the console through the container's logger.
    private final Logger logger;

    @Getter
    @Nullable
    private PALModHost host;
    @Nullable
    private PreAuthListener preAuthListener;

    @Inject
    public PALSpongePlugin(
            PluginContainer container,
            @ConfigDir(sharedRoot = false) Path configDir,
            Metrics.Factory metricsFactory
    ) {
        this.container = container;
        this.logger = container.logger();
        this.configDir = configDir;
        this.metricsFactory = metricsFactory;
    }

    @Listener
    public void onStarted(StartedEngineEvent<Server> event) {
        File dataFolder = configDir.toFile();

        host = new PALModHost(dataFolder, Platform.SPONGE);
        host.setModVersion(container.metadata().version().toString());
        if (!host.start()) {
            logger.error("PAL could not start. Players will fall back to plain offline login.");
            host = null;
            return;
        }

        host.bindTransport(new SpongeTransport());
        host.bindPlayers(new SpongePlayers(container), () -> Sponge.server().isOnlineModeEnabled());

        preAuthListener = new PreAuthListener(this::guard);
        Sponge.eventManager().registerListeners(container, preAuthListener);
        Sponge.eventManager().registerListener(EventListenerRegistration
                .builder(SpongeApi.getQuitEvent())
                .plugin(container)
                .order(Order.DEFAULT)
                .listener(this::onQuit)
                .build());

        ForwardingOptions forwarding = host.loadForwardingOptions();
        ForwardingRegistry.enableLegacy(forwarding.getMode() == ForwardingMode.LEGACY);
        if (forwarding.getMode() == ForwardingMode.LEGACY)
            logger.info("PAL is reading BungeeCord/Velocity-legacy forwarding from the handshake.");
        else if (forwarding.getMode() == ForwardingMode.VELOCITY_MODERN)
            logger.warn("forwarding.mode=VELOCITY_MODERN is not supported on Sponge yet; only LEGACY is. PAL will not answer Velocity's handshake.");

        metricsFactory.make(33454);
        logger.info("PAL initialized on SPONGE.");
    }

    @Listener
    public void onStopping(StoppingEngineEvent<Server> event) {
        if (host == null) return;
        host.stop();
        host = null;
    }

    @Listener
    public void onRegisterCommands(RegisterCommandEvent<Command.Parameterized> event) {
        PALCommands.register(event, container, this::getHost);
    }

    /** Tells the proxy this is a Sponge server, and starts the pre-auth clock. */
    @Listener
    public void onJoin(ServerSideConnectionEvent.Join event) {
        if (host == null) return;

        host.getProxyMessages().announce(event.player().uniqueId());

        String name = event.player().name();
        java.util.Optional<ForwardedIdentity> forwarded = ForwardingRegistry.take(name);
        if (forwarded.isPresent()) {
            ForwardedIdentity identity = forwarded.get();
            host.getGuard().join(event.player().uniqueId(), name,
                    identity.getAddress(), identity.isOnlineMode(), identity.getUniqueId());
        } else {
            host.getGuard().join(event.player().uniqueId(), name);
        }
    }

    /**
     * Leave replaced Disconnect in API 11 and both carry the player the same way, but a
     * {@code @Listener} cannot say that: Sponge scans every declared method of the class,
     * so a parameter type the running API does not have fails the whole scan. Registering
     * the one that exists by class keeps the other listeners out of it.
     */
    private void onQuit(Event event) {
        if (host == null) return;

        UUID playerId = SpongeApi.quitPlayerId(event);
        if (playerId == null) return;

        host.getProxyMessages().forget(playerId);
        host.getGuard().quit(playerId);
    }

    @Nullable
    private com.bitaspire.pal.mod.auth.PreAuthGuard guard() {
        return host == null ? null : host.getGuard();
    }
}
