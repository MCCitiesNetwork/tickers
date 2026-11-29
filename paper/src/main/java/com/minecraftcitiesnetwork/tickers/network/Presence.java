package com.minecraftcitiesnetwork.tickers.network;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Who is online, and on which server, across the network. Every method does network IO.
 *
 * <p>When Redis is unreachable nobody has an entry, so callers that would act on absence ask
 * {@link #where}, {@link #whereAll} or {@link #knownUnstaffed}, or check {@link #settled()} and
 * use a read that says when it failed: {@link #read} or {@link #readAll}.
 */
public interface Presence {

    /**
     * Reads the entries of these players, in one round trip.
     *
     * @return the entries of those who are present, or nothing when presence could not be read.
     *         Only this knows a player with no entry from a read that failed
     */
    @NotNull Optional<Map<UUID, PresenceEntry>> read(@NotNull Collection<UUID> players);

    /** The player's entry. A read that failed looks the same as no entry: see {@link #where}. */
    default @NotNull Optional<PresenceEntry> of(@NotNull UUID player) {
        return Optional.ofNullable(ofAll(List.of(player)).get(player));
    }

    /**
     * The entries of the players who are present; absent players are simply missing, and so is
     * everyone when the read failed. For "who is here"; anything that acts on who is missing
     * asks {@link #whereAll}.
     */
    default @NotNull Map<UUID, PresenceEntry> ofAll(@NotNull Collection<UUID> players) {
        return read(players).orElse(Map.of());
    }

    /**
     * Where one player is. Anything that tells a person "offline", or refuses them something
     * because someone is, asks this and not {@link #of}: it is the one place that knows a missing
     * entry from an unknown one.
     */
    default @NotNull Whereabouts where(@NotNull UUID player) {
        return whereAll(List.of(player)).get(player);
    }

    /**
     * Where each of these players is, in one round trip: {@link #where} for many. Every player
     * asked about has an answer. An entry that is there is believed; a missing one means absent
     * only when the read succeeded and presence has settled.
     */
    default @NotNull Map<UUID, Whereabouts> whereAll(@NotNull Collection<UUID> players) {
        Optional<Map<UUID, PresenceEntry>> read = healthy() ? read(players) : Optional.empty();
        Whereabouts missing = read.isPresent() && settled() ? new Whereabouts.Absent() : new Whereabouts.Unknown();
        Map<UUID, PresenceEntry> present = read.orElse(Map.of());
        Map<UUID, Whereabouts> answers = new HashMap<>();
        for (UUID player : players) {
            PresenceEntry entry = present.get(player);
            answers.put(player, entry != null ? new Whereabouts.Present(entry) : missing);
        }
        return Map.copyOf(answers);
    }

    /**
     * Reads the entries of everyone present on the network.
     *
     * @return their entries, or nothing when presence could not be read. Only this knows a network
     *         with nobody on it from a read that failed
     */
    @NotNull Optional<Map<UUID, PresenceEntry>> readAll();

    /**
     * Everyone present on the network, and nobody when the read failed. For "who is here";
     * anything that acts on nobody being there asks {@link #readAll} or {@link #knownUnstaffed}.
     */
    default @NotNull Map<UUID, PresenceEntry> all() {
        return readAll().orElse(Map.of());
    }

    /**
     * Whether presence really says that no staff member is on duty anywhere: it has settled, the
     * read succeeded, and nobody in it is staff and on duty. Anything that refuses a player
     * something for want of staff asks this: a read that failed, or a presence that is still
     * filling up again, is not "nobody".
     */
    default boolean knownUnstaffed() {
        if (!healthy() || !settled()) {
            return false;
        }
        Optional<Map<UUID, PresenceEntry>> everyone = readAll();
        return everyone.isPresent()
                && everyone.get().values().stream().noneMatch(entry -> entry.staff() && entry.onDuty());
    }

    /**
     * Records players as present, until their entries' time-to-live runs out, whatever was
     * recorded before. For a join: the player is on that server now.
     *
     * @return whether it was recorded. If not, it must be tried again: nothing else may take a
     *         player from the server they were on before
     */
    boolean touchAll(@NotNull Map<UUID, PresenceEntry> present);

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
