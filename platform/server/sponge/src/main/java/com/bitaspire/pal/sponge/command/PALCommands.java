package com.bitaspire.pal.sponge.command;

import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.auth.AuthRequest;
import com.bitaspire.pal.auth.AuthResult;
import com.bitaspire.pal.mod.Messages;
import com.bitaspire.pal.mod.ModReply;
import com.bitaspire.pal.sponge.compat.SpongeApi;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.plugin.PluginContainer;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.function.Supplier;

/**
 * The same four commands as the other loaders, against Sponge's command API rather than
 * Brigadier: a SpongeAPI plugin never sees vanilla's dispatcher.
 */
public final class PALCommands {

    private static final Parameter.Value<String> PASSWORD = Parameter.string().key("password").build();
    private static final Parameter.Value<String> CONFIRM = Parameter.string().key("confirm").build();
    private static final Parameter.Value<String> CODE = Parameter.string().key("code").build();
    private static final Parameter.Value<String> TARGET = Parameter.string().key("player").build();

    private PALCommands() {
    }

    public static void register(
            @NotNull RegisterCommandEvent<Command.Parameterized> event,
            @NotNull PluginContainer container,
            @NotNull Supplier<PALModHost> host
    ) {
        event.register(container, Command.builder()
                .addParameters(PASSWORD, CONFIRM)
                .executor(ctx -> register(ctx, host.get()))
                .build(), "register");

        event.register(container, Command.builder()
                .addParameter(PASSWORD)
                .executor(ctx -> login(ctx, host.get()))
                .build(), "login");

        event.register(container, Command.builder()
                .executor(ctx -> logout(ctx, host.get()))
                .build(), "logout");

        event.register(container, Command.builder()
                .executor(ctx -> premium(ctx, host.get()))
                .build(), "premium");

        event.register(container, Command.builder()
                .addChild(Command.builder()
                        .executor(ctx -> twoFactor(ctx, host.get(), Action.SETUP, ""))
                        .build(), "setup")
                .addChild(Command.builder()
                        .addParameter(CODE)
                        .executor(ctx -> twoFactor(ctx, host.get(), Action.CONFIRM, ctx.requireOne(CODE)))
                        .build(), "confirm")
                .addChild(Command.builder()
                        .addParameter(CODE)
                        .executor(ctx -> twoFactor(ctx, host.get(), Action.DISABLE, ctx.requireOne(CODE)))
                        .build(), "disable")
                .addChild(Command.builder()
                        .addParameter(CODE)
                        .executor(ctx -> twoFactor(ctx, host.get(), Action.RECOVERY, ctx.requireOne(CODE)))
                        .build(), "recovery")
                // A bare code answers a login challenge; the children above win first.
                .addParameter(CODE)
                .executor(ctx -> twoFactor(ctx, host.get(), Action.VERIFY, ctx.requireOne(CODE)))
                .build(), "2fa");

        // Sponge has a real permission system, unlike the mod loaders, so this is a node
        // rather than an operator level.
        event.register(container, Command.builder()
                .permission("pal.admin")
                .addChild(Command.builder()
                        .executor(ctx -> reload(ctx, host.get()))
                        .build(), "reload")
                .addChild(admin(host, Admin.ACCOUNT, false), "account")
                .addChild(admin(host, Admin.FORCE_LOGIN, false), "force-login")
                .addChild(admin(host, Admin.FORCE_LOGOUT, false), "force-logout")
                .addChild(admin(host, Admin.UNREGISTER, false), "unregister")
                .addChild(admin(host, Admin.RESET_PASSWORD, true), "reset-password")
                .build(), "pal");
    }

    private enum Action { SETUP, CONFIRM, DISABLE, RECOVERY, VERIFY }

    private enum Admin { ACCOUNT, FORCE_LOGIN, FORCE_LOGOUT, UNREGISTER, RESET_PASSWORD }

    private static Command.Parameterized admin(
            @NotNull Supplier<PALModHost> host, @NotNull Admin action, boolean withPassword) {
        Command.Builder builder = Command.builder().addParameter(TARGET);
        if (withPassword) builder.addParameter(PASSWORD);

        return builder.executor(ctx -> admin(ctx, host.get(), action, withPassword)).build();
    }

    private static CommandResult twoFactor(
            CommandContext ctx, @Nullable PALModHost host, Action action, String code) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return CommandResult.success();

        java.util.UUID playerId = player.uniqueId();
        String name = player.name();
        InetAddress address = address(player, host);

        java.util.concurrent.CompletionStage<ModReply> stage;
        switch (action) {
            case SETUP: stage = host.twoFactorSetup(playerId, name, address); break;
            case CONFIRM: stage = host.twoFactorConfirm(playerId, name, address, code); break;
            case DISABLE: stage = host.twoFactorDisable(playerId, name, address, code); break;
            case RECOVERY: stage = host.twoFactorVerify(playerId, name, address, code, true); break;
            default: stage = host.twoFactorVerify(playerId, name, address, code, false); break;
        }

        stage.whenComplete((reply, error) -> send(player, host.getMessages().format(reply, error)));
        return CommandResult.success();
    }

    private static CommandResult reload(CommandContext ctx, @Nullable PALModHost host) {
        if (host == null) return CommandResult.success();

        host.reload();
        source(ctx, host.getMessages().format(ModReply.of("admin.reloaded"), null));
        return CommandResult.success();
    }

    private static CommandResult admin(
            CommandContext ctx, @Nullable PALModHost host, Admin action, boolean withPassword) {
        if (host == null) return CommandResult.success();

        String target = ctx.requireOne(TARGET);
        String by = ctx.cause().first(ServerPlayer.class).map(ServerPlayer::name).orElse("console");

        java.util.concurrent.CompletionStage<ModReply> stage;
        switch (action) {
            case ACCOUNT: stage = host.adminAccount(target); break;
            case FORCE_LOGOUT: stage = host.adminForceLogout(target, by); break;
            case UNREGISTER: stage = host.adminUnregister(target, by); break;
            case RESET_PASSWORD: stage = host.adminResetPassword(target, ctx.requireOne(PASSWORD), by); break;
            default:
                // A session is bound to an address, so this one needs them connected.
                java.util.Optional<ServerPlayer> online = Sponge.server().player(target);
                if (!online.isPresent()) {
                    source(ctx, host.getMessages().format(
                            ModReply.of("admin.player-required", "player", target), null));
                    return CommandResult.success();
                }
                stage = host.adminForceLogin(target, address(online.get(), host), by);
                break;
        }

        stage.whenComplete((reply, error) -> source(ctx, host.getMessages().format(reply, error)));
        return CommandResult.success();
    }

    /** Answers whoever ran the command, player or console. */
    private static void source(CommandContext ctx, String text) {
        ctx.cause().audience().sendMessage(LegacyComponentSerializer.legacySection().deserialize(text));
    }

    private static CommandResult register(CommandContext ctx, @Nullable PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return CommandResult.success();

        AuthRequest request = AuthRequest.register(
                player.uniqueId(), player.name(),
                ctx.requireOne(PASSWORD), ctx.requireOne(CONFIRM), address(player, host));

        host.getAuthService().register(request)
                .whenComplete((result, error) -> reply(player, host, result, error, "auth.registered"));
        return CommandResult.success();
    }

    private static CommandResult login(CommandContext ctx, @Nullable PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return CommandResult.success();

        AuthRequest request = AuthRequest.command(
                player.uniqueId(), player.name(), ctx.requireOne(PASSWORD), address(player, host));

        host.getAuthService().login(request)
                .whenComplete((result, error) -> reply(player, host, result, error, "auth.logged-in"));
        return CommandResult.success();
    }

    private static CommandResult logout(CommandContext ctx, @Nullable PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return CommandResult.success();

        AuthRequest request = AuthRequest.command(
                player.uniqueId(), player.name(), null, address(player, host));

        host.getAuthService().logout(request)
                .whenComplete((result, error) -> reply(player, host, result, error, "auth.logged-out"));
        return CommandResult.success();
    }

    private static CommandResult premium(CommandContext ctx, @Nullable PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return CommandResult.success();

        Messages messages = host.getMessages();
        host.getAccountService().findByName(player.name()).whenComplete((account, error) -> {
            if (error != null || !account.isPresent()) {
                send(player, messages.get("premium.needs-account"));
                return;
            }

            PALAccount current = account.get();
            if (current.getType() == PALAccount.Type.PREMIUM) {
                send(player, messages.get("premium.already"));
                return;
            }

            host.markAccountPremium(current).whenComplete((ok, updateError) ->
                    send(player, updateError != null
                            ? messages.get("auth.error", "error", updateError.getMessage())
                            : messages.get("premium.marked")));
        });
        return CommandResult.success();
    }

    /**
     * Answers the player and moves the guard: a successful login is what lifts the
     * pre-auth restrictions and tells the proxy it can stop holding them.
     */
    private static void reply(
            ServerPlayer player, PALModHost host,
            @Nullable AuthResult result, @Nullable Throwable error, String successKey
    ) {
        Messages messages = host.getMessages();
        if (error != null) {
            send(player, messages.get("auth.error", "error", String.valueOf(error.getMessage())));
            return;
        }

        if (result == null) {
            send(player, messages.get("auth.not-available"));
            return;
        }

        if (result.getType() == AuthResult.Type.SUCCESS) {
            if ("auth.logged-out".equals(successKey)) host.getGuard().unauthenticated(player.uniqueId());
            else host.getGuard().authenticated(player.uniqueId());
        }

        send(player, messages.forResult(result, successKey));
    }

    /**
     * Callbacks arrive on database threads, so hop back to the server thread.
     *
     * <p>{@code get()} rather than {@code orElseThrow()}: the no-argument overload is
     * Java 10, and the legacy range compiles for Java 8.
     */
    private static void send(ServerPlayer player, String text) {
        Sponge.server().scheduler().executor(Sponge.pluginManager().plugin("pal").get())
                .execute(() -> player.sendMessage(
                        LegacyComponentSerializer.legacySection().deserialize(text)));
    }

    @Nullable
    private static ServerPlayer player(CommandContext ctx) {
        return ctx.cause().first(ServerPlayer.class).orElse(null);
    }

    /** The proxy's forwarded address wins: the socket one is the proxy itself. */
    @Nullable
    private static InetAddress address(ServerPlayer player, PALModHost host) {
        InetAddress forwarded = host.getProxyMessages().addressOf(player.uniqueId());
        if (forwarded != null) return forwarded;

        InetSocketAddress remote = SpongeApi.addressOf(player);
        return remote == null ? null : remote.getAddress();
    }
}
