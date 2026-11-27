package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Who is online, and on which server, across the network. Every method does network IO.
 *
 * <p>When Redis is unreachable every player reads as absent, so callers that would act on
 * absence must check {@link #settled()} first.
 */
public interface Presence {

    @NotNull Optional<PresenceEntry> of(@NotNull UUID player);

    /**
     * Where one player is. Anything that tells a person "offline", or refuses them something
     * because someone is, asks this and not {@link #of}: it is the one place that knows a missing
     * entry from an unknown one.
     */
    default @NotNull Whereabouts where(@NotNull UUID player) {
        if (!healthy()) {
            return new Whereabouts.Unknown();
        }
        Optional<PresenceEntry> entry = of(player);
        if (entry.isPresent()) {
            return new Whereabouts.Present(entry.get());
        }
        return settled() ? new Whereabouts.Absent() : new Whereabouts.Unknown();
    }

    /** The entries of the players who are present; absent players are simply missing. */
    @NotNull Map<UUID, PresenceEntry> ofAll(@NotNull Collection<UUID> players);

    /** Everyone present on the network. */
    @NotNull Map<UUID, PresenceEntry> all();

    boolean anyStaffOnDuty();

    /**
     * Records players as present, until their entries' time-to-live runs out, whatever was
     * recorded before. For a join: the player is on that server now.
     *
     * @return whether it was recorded. If not, it must be tried again: nothing else may take a
     *         player from the server they were on before
     */
    boolean touchAll(@NotNull Map<UUID, PresenceEntry> present);

    default void touch(@NotNull UUID player, @NotNull PresenceEntry entry) {
        touchAll(Map.of(player, entry));
    }

    /**
     * Renews players a server already holds: each is recorded only if absent or already recorded
     * on that server. What a server knew a moment ago must not take a player from the server they
     * have joined since.
     */
    void refreshAll(@NotNull String server, @NotNull Map<UUID, PresenceEntry> present);

    /**
     * Records players as gone from a server. An entry another server has written since is left
     * alone: a player who switched server is present there, and the two servers' writes can land
     * in either order.
     */
    void removeFrom(@NotNull String server, @NotNull Collection<UUID> players);

    /** Whether presence can be read right now. */
    boolean healthy();

    /**
     * Whether a missing player really is absent: presence has been readable for long enough that
     * every server has reported its players again. After Redis restarts it may come back empty,
     * and for a while nobody is in it. Anything that acts on absence checks this, not
     * {@link #healthy()}.
     */
    boolean settled();
}
