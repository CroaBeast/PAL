package com.bitaspire.pal.proxy.identity;

import lombok.experimental.UtilityClass;
import com.bitaspire.pal.proxy.connection.ConnectionRequest;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.floodgate.api.player.FloodgatePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@UtilityClass
class FloodgateIdentitySupport {

    @NotNull
    ConnectionRequest apply(@NotNull ConnectionRequest request) {
        if (request.getUniqueId() == null) return request;

        try {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api == null) return request;

            FloodgatePlayer player = api.getPlayer(request.getUniqueId());
            // Linked players can join under their Java UUID. Match by UUID only: the name is chosen by the client.
            if (player == null) {
                for (FloodgatePlayer candidate : api.getPlayers()) {
                    if (request.getUniqueId().equals(candidate.getCorrectUniqueId())
                            || request.getUniqueId().equals(candidate.getJavaUniqueId())) {
                        player = candidate;
                        break;
                    }
                }
            }
            if (player == null) return request;

            UUID uniqueId = firstUniqueId(player.getCorrectUniqueId(), request.getUniqueId());
            String name = firstNonBlank(player.getCorrectUsername(), request.getName());
            boolean linkedJava = false;

            if (player.isLinked()) {
                uniqueId = firstUniqueId(player.getJavaUniqueId(), uniqueId);
                name = firstNonBlank(player.getJavaUsername(), name);
                linkedJava = true;
            }

            return request.toBuilder()
                    .uniqueId(uniqueId)
                    .name(name)
                    .bedrockVerified(true)
                    .linkedJava(linkedJava)
                    .build();
        } catch (NoClassDefFoundError ignored) {
            return request;
        } catch (Exception ignored) {
            return request;
        }
    }

    @NotNull
    UUID firstUniqueId(@Nullable UUID first, @NotNull UUID second) {
        return first == null ? second : first;
    }

    @NotNull
    String firstNonBlank(@Nullable String first, @NotNull String second) {
        return first == null || first.trim().isEmpty() ? second : first;
    }
}
