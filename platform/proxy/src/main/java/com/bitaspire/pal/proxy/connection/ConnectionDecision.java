package com.bitaspire.pal.proxy.connection;

import com.bitaspire.pal.proxy.identity.IdentityResult;
import com.bitaspire.pal.proxy.session.AuthSession;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectionDecision {

    public enum Type {
        ALLOW,
        DENY,
        REDIRECT
    }

    /** Why the guard decided what it decided. Only the console log reads this. */
    public enum Outcome {
        ALLOWED,
        SESSION_RESUMED,
        AUTO_LOGIN,
        AUTH_REQUIRED,
        ALREADY_AUTHENTICATED,
        DENIED
    }

    private final Type type;
    private final String reason;
    private final String targetServer;
    private final IdentityResult identity;
    private final AuthSession session;
    private final Outcome outcome;

    @NotNull
    public static ConnectionDecision allow() {
        return new ConnectionDecision(Type.ALLOW, null, null, null, null, Outcome.ALLOWED);
    }

    @NotNull
    public static ConnectionDecision allow(@NotNull AuthSession session) {
        return new ConnectionDecision(Type.ALLOW, null, null, null, session, Outcome.SESSION_RESUMED);
    }

    @NotNull
    public static ConnectionDecision allow(@NotNull IdentityResult identity) {
        return new ConnectionDecision(Type.ALLOW, null, null, identity, null, Outcome.ALLOWED);
    }

    @NotNull
    public static ConnectionDecision deny(@NotNull String reason) {
        return new ConnectionDecision(Type.DENY, reason, null, null, null, Outcome.DENIED);
    }

    @NotNull
    public static ConnectionDecision redirect(@NotNull String targetServer, @Nullable String reason) {
        return new ConnectionDecision(Type.REDIRECT, reason, targetServer, null, null, Outcome.AUTH_REQUIRED);
    }

    @NotNull
    public static ConnectionDecision redirect(@NotNull String targetServer, @Nullable String reason, @Nullable IdentityResult identity) {
        return new ConnectionDecision(Type.REDIRECT, reason, targetServer, identity, null, Outcome.AUTH_REQUIRED);
    }

    @NotNull
    ConnectionDecision outcome(@NotNull Outcome outcome) {
        return new ConnectionDecision(type, reason, targetServer, identity, session, outcome);
    }

    public boolean isAllowed() {
        return type == Type.ALLOW || type == Type.REDIRECT;
    }
}
