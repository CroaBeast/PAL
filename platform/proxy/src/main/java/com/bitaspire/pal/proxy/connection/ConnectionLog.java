package com.bitaspire.pal.proxy.connection;

import com.bitaspire.pal.proxy.realm.Realms;
import com.bitaspire.pal.proxy.session.AuthSession;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The console line a guard decision is worth, so Velocity and BungeeCord print the
 * same text for the same event.
 */
@UtilityClass
public class ConnectionLog {

    /**
     * @param full false on server switches, where only the events that change where a
     *             player ends up are worth a line; a resumed session is not one of them.
     * @return the line to log, or null when the decision says nothing an operator needs.
     */
    @Nullable
    public String line(@NotNull ConnectionRequest request, @NotNull ConnectionDecision decision, boolean full) {
        String who = request.getName() + " (" + address(request) + ")";

        switch (decision.getOutcome()) {
            case DENIED:
                return who + " was denied: " + decision.getReason() + ".";
            case AUTH_REQUIRED:
                return who + " is not authenticated, sending to '" + decision.getTargetServer() + "'.";
            case ALREADY_AUTHENTICATED:
                return who + " is already authenticated, sending to '" + decision.getTargetServer() + "'.";
            case AUTO_LOGIN:
                return who + " was auto-logged in as " + identity(decision) + ".";
            case SESSION_RESUMED:
                return full ? who + " resumed an authenticated session." : null;
            default:
                return null;
        }
    }

    public boolean isFailure(@NotNull ConnectionDecision decision) {
        return decision.getType() == ConnectionDecision.Type.DENY;
    }

    @NotNull
    private String identity(@NotNull ConnectionDecision decision) {
        AuthSession session = decision.getSession();
        if (session == null) return "a verified identity";

        return session.getSource() == null
                ? session.getIdentityType().toString()
                : session.getIdentityType() + " by " + session.getSource();
    }

    @NotNull
    private String address(@NotNull ConnectionRequest request) {
        String address = Realms.hostAddress(request.getAddress());
        return address == null ? "unknown address" : address;
    }
}
