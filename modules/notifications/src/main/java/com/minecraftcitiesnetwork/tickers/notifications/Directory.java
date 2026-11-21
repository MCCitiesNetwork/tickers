package com.minecraftcitiesnetwork.tickers.notifications;

import com.minecraftcitiesnetwork.tickers.api.ProfileView;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/** The few things the notifier asks about people, so a test needs no whole ticket system. */
public interface Directory {

    @NotNull String serverId();

    /** The on-duty staff on this server, optionally of one tier. Main thread only. */
    @NotNull Set<UUID> onlineStaffHere(@NotNull Optional<String> tier);

    @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastHere(@NotNull Optional<String> tier);

    @NotNull CompletableFuture<Optional<String>> serverOf(@NotNull UUID player);

    @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player);

    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players);

    static @NotNull Directory of(@NotNull TicketsApi api) {
        return new Directory() {
            @Override
            public @NotNull String serverId() {
                return api.serverId();
            }

            @Override
            public @NotNull Set<UUID> onlineStaffHere(@NotNull Optional<String> tier) {
                return api.onlineStaffHere(tier);
            }

            @Override
            public @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastHere(@NotNull Optional<String> tier) {
                return api.offlineStaffLastOn(api.serverId(), tier);
            }

            @Override
            public @NotNull CompletableFuture<Optional<String>> serverOf(@NotNull UUID player) {
                return api.serverOf(player);
            }

            @Override
            public @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player) {
                return api.profile(player);
            }

            @Override
            public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
                return api.names().namesOf(players);
            }
        };
    }
}
