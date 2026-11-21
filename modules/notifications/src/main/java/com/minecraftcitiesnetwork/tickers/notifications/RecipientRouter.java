package com.minecraftcitiesnetwork.tickers.notifications;

import com.minecraftcitiesnetwork.tickers.api.ProfileView;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Decides which recipients this server sends to. Every server sees every ticket event, and each
 * has its own notification system, so each sends only to the people it is responsible for:
 * those on it, and those who are offline and were last on it. That way everyone is reached once,
 * through the Discord link and preferences of the right server.
 */
public final class RecipientRouter {

    private RecipientRouter() {
    }

    /**
     * @param onlineHere  staff on this server
     * @param offlineStaff staff who are not on the network, with where they were last
     */
    public static @NotNull Set<UUID> staffRecipients(@NotNull String thisServer, @NotNull Collection<UUID> onlineHere,
                                                    @NotNull Collection<ProfileView> offlineStaff) {
        Set<UUID> recipients = new HashSet<>(onlineHere);
        for (ProfileView profile : offlineStaff) {
            if (profile.lastServer().equals(thisServer)) {
                recipients.add(profile.uuid());
            }
        }
        return recipients;
    }

    /**
     * Whether this server sends to one particular person.
     *
     * @param currentServer the server they are on now; empty when they are offline
     * @param profile       what is remembered about them; empty when they have never joined
     */
    public static boolean sendsTo(@NotNull String thisServer, @NotNull Optional<String> currentServer,
                                  @NotNull Optional<ProfileView> profile) {
        if (currentServer.isPresent()) {
            return currentServer.get().equals(thisServer);
        }
        return profile.map(known -> known.lastServer().equals(thisServer)).orElse(false);
    }
}
