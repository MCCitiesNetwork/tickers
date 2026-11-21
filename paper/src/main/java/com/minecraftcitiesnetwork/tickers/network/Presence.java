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

    /** The entries of the players who are present; absent players are simply missing. */
    @NotNull Map<UUID, PresenceEntry> ofAll(@NotNull Collection<UUID> players);

    /** Everyone present on the network. */
    @NotNull Map<UUID, PresenceEntry> all();

    boolean anyStaffOnDuty();

    /** Records a player as present, until the entry's time-to-live runs out. */
    void touch(@NotNull UUID player, @NotNull PresenceEntry entry);

    void remove(@NotNull UUID player);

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
