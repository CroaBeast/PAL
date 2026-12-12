package com.bitaspire.pal.neoforge.command;

import lombok.experimental.UtilityClass;
import com.bitaspire.pal.PALModHost;
import com.bitaspire.pal.account.PALAccount;
import com.bitaspire.pal.auth.AuthRequest;
import com.bitaspire.pal.auth.AuthResult;
import com.bitaspire.pal.mod.Messages;
import com.bitaspire.pal.mod.ModReply;
import com.bitaspire.pal.neoforge.mixin.ConnectionAccessor;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
//? if <1.19 {
/*import net.minecraft.network.chat.TextComponent;
*///?}
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.Predicate;
import java.util.function.Supplier;

@UtilityClass
public class PALCommands {

    public void register(@NotNull CommandDispatcher<CommandSourceStack> dispatcher,
                                @NotNull Supplier<PALModHost> host) {

        dispatcher.register(Commands.literal("register")
                .then(Commands.argument("password", StringArgumentType.word())
                        .then(Commands.argument("confirm", StringArgumentType.word())
                                .executes(ctx -> register(ctx, host.get())))));

        dispatcher.register(Commands.literal("login")
                .then(Commands.argument("password", StringArgumentType.word())
                        .executes(ctx -> login(ctx, host.get()))));

        dispatcher.register(Commands.literal("logout")
                .executes(ctx -> logout(ctx, host.get())));

        dispatcher.register(Commands.literal("premium")
                .executes(ctx -> premium(ctx, host.get())));

        dispatcher.register(Commands.literal("2fa")
                .then(Commands.literal("setup")
                        .executes(ctx -> twoFactor(ctx, host.get(), Action.SETUP, "")))
                .then(Commands.literal("confirm")
                        .then(Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> twoFactor(ctx, host.get(), Action.CONFIRM, code(ctx)))))
                .then(Commands.literal("disable")
                        .then(Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> twoFactor(ctx, host.get(), Action.DISABLE, code(ctx)))))
                .then(Commands.literal("recovery")
                        .then(Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> twoFactor(ctx, host.get(), Action.RECOVERY, code(ctx)))))
                // Last, so the literals above win: a bare code answers a login challenge.
                .then(Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> twoFactor(ctx, host.get(), Action.VERIFY, code(ctx)))));

        // Level 3 is the vanilla bar for commands that act on other players, and it is the
        // only permission model a mod loader has without dragging in a permissions mod. The
        // tree stays reachable by anyone so a non-admin gets admin.no-permission instead of
        // vanilla's "Unknown command"; each branch checks admins() itself via checkAdmin().
        dispatcher.register(Commands.literal("pal")
                .then(Commands.literal("reload")
                        .executes(ctx -> reload(ctx, host.get())))
                .then(Commands.literal("account")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> admin(ctx, host.get(), Admin.ACCOUNT, ""))))
                .then(Commands.literal("force-login")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> admin(ctx, host.get(), Admin.FORCE_LOGIN, ""))))
                .then(Commands.literal("force-logout")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> admin(ctx, host.get(), Admin.FORCE_LOGOUT, ""))))
                .then(Commands.literal("unregister")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .executes(ctx -> admin(ctx, host.get(), Admin.UNREGISTER, ""))))
                .then(Commands.literal("reset-password")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("password", StringArgumentType.string())
                                        .executes(ctx -> admin(ctx, host.get(), Admin.RESET_PASSWORD,
                                                StringArgumentType.getString(ctx, "password")))))));
    }

    /**
     * Who may run the admin tree. Level 3 in every version, but 1.21.11 replaced the
     * integer levels with permission sets, so the check has to be built either way.
     */
    Predicate<CommandSourceStack> admins() {
        //? if >=1.21.11 {
        /*return Commands.hasPermission(Commands.LEVEL_ADMINS);
        *///?} else {
        return source -> source.hasPermission(3);
        //?}
    }

    enum Action { SETUP, CONFIRM, DISABLE, RECOVERY, VERIFY }

    enum Admin { ACCOUNT, FORCE_LOGIN, FORCE_LOGOUT, UNREGISTER, RESET_PASSWORD }

    /** Replies with admin.no-permission and refuses when the source is not level 3. */
    boolean checkAdmin(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        if (admins().test(ctx.getSource())) return true;

        source(ctx, host.getMessages().format(ModReply.of("admin.no-permission"), null));
        return false;
    }

    String code(CommandContext<CommandSourceStack> ctx) {
        return StringArgumentType.getString(ctx, "code");
    }

    int twoFactor(CommandContext<CommandSourceStack> ctx, PALModHost host, Action action, String code) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return 0;

        MinecraftServer server = ctx.getSource().getServer();
        UUID playerId = player.getUUID();
        String name = name(player);
        InetAddress address = address(player, host);

        CompletionStage<ModReply> stage;
        switch (action) {
            case SETUP: stage = host.twoFactorSetup(playerId, name, address); break;
            case CONFIRM: stage = host.twoFactorConfirm(playerId, name, address, code); break;
            case DISABLE: stage = host.twoFactorDisable(playerId, name, address, code); break;
            case RECOVERY: stage = host.twoFactorVerify(playerId, name, address, code, true); break;
            default: stage = host.twoFactorVerify(playerId, name, address, code, false); break;
        }

        stage.whenComplete((reply, error) -> send(server, player, host.getMessages().format(reply, error)));
        return 1;
    }

    int reload(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        if (host == null) return 0;
        if (!checkAdmin(ctx, host)) return 0;

        host.reload();
        source(ctx, host.getMessages().format(ModReply.of("admin.reloaded"), null));
        return 1;
    }

    int admin(CommandContext<CommandSourceStack> ctx, PALModHost host, Admin action, String password) {
        if (host == null) return 0;
        if (!checkAdmin(ctx, host)) return 0;

        String target = StringArgumentType.getString(ctx, "player");
        String by = ctx.getSource().getTextName();
        MinecraftServer server = ctx.getSource().getServer();

        CompletionStage<ModReply> stage;
        switch (action) {
            case ACCOUNT: stage = host.adminAccount(target); break;
            case FORCE_LOGOUT: stage = host.adminForceLogout(target, by); break;
            case UNREGISTER: stage = host.adminUnregister(target, by); break;
            case RESET_PASSWORD: stage = host.adminResetPassword(target, password, by); break;
            default:
                // A session is bound to an address, so this one needs them connected.
                ServerPlayer online = server.getPlayerList().getPlayerByName(target);
                if (online == null) {
                    source(ctx, host.getMessages().format(
                            ModReply.of("admin.player-required", "player", target), null));
                    return 0;
                }
                stage = host.adminForceLogin(target, address(online, host), by);
                break;
        }

        stage.whenComplete((reply, error) -> server.execute(() ->
                source(ctx, host.getMessages().format(reply, error))));
        return 1;
    }

    /** Answers whoever ran the command, player or console. */
    void source(CommandContext<CommandSourceStack> ctx, String text) {
        // 1.20.3 made the success message a supplier, so it is only built when something
        // is listening.
        //? if >=1.20.3 {
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        //?} else if >=1.19 {
        /*ctx.getSource().sendSuccess(Component.literal(text), false);
        *///?} else {
        /*ctx.getSource().sendSuccess(new TextComponent(text), false);
        *///?}
    }

    /** authlib's GameProfile became a record in the build shipped with 1.21.9. */
    public String name(net.minecraft.world.entity.player.Player player) {
        //? if >=1.21.9 {
        /*return player.getGameProfile().name();
        *///?} else {
        return player.getGameProfile().getName();
        //?}
    }

    int register(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return 0;
        MinecraftServer server = ctx.getSource().getServer();

        AuthRequest request = AuthRequest.register(
                player.getUUID(), name(player),
                StringArgumentType.getString(ctx, "password"),
                StringArgumentType.getString(ctx, "confirm"),
                address(player, host));

        host.getAuthService().register(request)
                .whenComplete((result, error) -> reply(server, player, host, result, error, "auth.registered"));
        return 1;
    }

    int login(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return 0;
        MinecraftServer server = ctx.getSource().getServer();

        AuthRequest request = AuthRequest.command(
                player.getUUID(), name(player),
                StringArgumentType.getString(ctx, "password"), address(player, host));

        host.getAuthService().login(request)
                .whenComplete((result, error) -> reply(server, player, host, result, error, "auth.logged-in"));
        return 1;
    }

    int logout(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return 0;
        MinecraftServer server = ctx.getSource().getServer();

        AuthRequest request = AuthRequest.command(
                player.getUUID(), name(player), null, address(player, host));

        host.getAuthService().logout(request)
                .whenComplete((result, error) -> reply(server, player, host, result, error, "auth.logged-out"));
        return 1;
    }

    /**
     * Marks the account as premium. From the next join on, the server asks for encryption
     * and Mojang verifies the session, with no password involved.
     */
    int premium(CommandContext<CommandSourceStack> ctx, PALModHost host) {
        ServerPlayer player = player(ctx);
        if (player == null || host == null) return 0;
        MinecraftServer server = ctx.getSource().getServer();

        String name = name(player);
        Messages messages = host.getMessages();

        host.getAccountService().findByName(name).whenComplete((account, error) -> {
            if (error != null || !account.isPresent()) {
                send(server, player, messages.get("premium.needs-account"));
                return;
            }

            PALAccount current = account.get();
            if (current.getType() == PALAccount.Type.PREMIUM) {
                send(server, player, messages.get("premium.already"));
                return;
            }

            host.markAccountPremium(current).whenComplete((ok, updateError) -> {
                if (updateError != null) {
                    send(server, player, messages.get("auth.error", "error", updateError.getMessage()));
                    return;
                }
                send(server, player, messages.get("premium.marked"));
            });
        });
        return 1;
    }

    /**
     * Answers the player and moves the guard: a successful login is what lifts the
     * pre-auth restrictions and tells the proxy it can stop holding them.
     */
    void reply(
            MinecraftServer server, ServerPlayer player, PALModHost host,
            @Nullable AuthResult result, @Nullable Throwable error, String successKey
    ) {
        Messages messages = host.getMessages();
        if (error != null) {
            send(server, player, messages.get("auth.error", "error", String.valueOf(error.getMessage())));
            return;
        }

        if (result == null) {
            send(server, player, messages.get("auth.not-available"));
            return;
        }

        if (result.getType() == AuthResult.Type.SUCCESS) {
            if ("auth.logged-out".equals(successKey)) host.getGuard().unauthenticated(player.getUUID());
            else host.getGuard().authenticated(player.getUUID());
        }

        send(server, player, messages.forResult(result, successKey));
    }

    /**
     * Callbacks arrive on database threads, so hop back to the server thread. The server
     * comes from the command source: Entity.getServer() was removed in 1.21.11.
     */
    void send(MinecraftServer server, ServerPlayer player, String text) {

        // 1.16 added the sender UUID; Util.NIL_UUID marks it as coming from the server.
        //? if >=1.19 {
        server.execute(() -> player.sendSystemMessage(Component.literal(text)));
        //?} else if >=1.16 {
        /*server.execute(() -> player.sendMessage(new TextComponent(text), net.minecraft.Util.NIL_UUID));
        *///?} else {
        /*server.execute(() -> player.sendMessage(new TextComponent(text)));
        *///?}
    }

    @Nullable
    ServerPlayer player(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getEntity() instanceof ServerPlayer
                ? (ServerPlayer) ctx.getSource().getEntity()
                : null;
    }

    /** The proxy's forwarded address wins: the socket one is the proxy itself. */
    @Nullable
    InetAddress address(ServerPlayer player, PALModHost host) {
        InetAddress forwarded = host.getProxyMessages().addressOf(player.getUUID());
        return forwarded != null ? forwarded : socketAddress(player);
    }

    @Nullable
    InetAddress socketAddress(ServerPlayer player) {
        // connection is private in every version, hence the accessor mixin.
        SocketAddress remote = ((ConnectionAccessor) player.connection)
                .pal$getConnection().getRemoteAddress();
        return remote instanceof InetSocketAddress ? ((InetSocketAddress) remote).getAddress() : null;
    }
}
