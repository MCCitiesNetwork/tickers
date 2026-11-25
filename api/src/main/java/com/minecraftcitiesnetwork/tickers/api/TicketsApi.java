package com.minecraftcitiesnetwork.tickers.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/**
 * What other plugins and Tickers' own feature modules may ask of Tickers. Get it from Bukkit's
 * services manager. Everything that reads the database returns a future, so it is safe to call
 * from the main thread; never block on one there.
 *
 * <p>Changes to tickets are announced as the events in {@code api.event}.
 */
public interface TicketsApi {

    /** This server's id, from network.yml. */
    @NotNull String serverId();

    @NotNull CompletableFuture<Optional<Ticket>> ticket(long id);

    @NotNull CompletableFuture<List<Ticket>> openTicketsOf(@NotNull UUID player);

    /**
     * Everyone on the ticket the player is part of that is being handled: one they own, lead or
     * help on. Empty when there is none.
     */
    @NotNull CompletableFuture<Optional<TicketMembers>> membersOf(@NotNull UUID player);

    /** Everyone on this ticket; empty when nobody is handling it. */
    @NotNull CompletableFuture<Optional<TicketMembers>> membersOfTicket(long ticketId);

    @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player);

    /**
     * Staff who are on duty, are not on the network right now, and were last on the given server.
     * Each server asks for its own, so that between them the servers reach every offline staff
     * member exactly once.
     *
     * <p>While who is online cannot be read, or has only just become readable again, everyone
     * counts as not on the network. That errs towards reaching someone twice, never towards
     * missing them.
     *
     * @param tier only staff of this tier, when given
     */
    @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastOn(@NotNull String serverId,
                                                                    @NotNull Optional<String> tier);

    /** The server a player is on right now; empty when they are not on the network, or it cannot be told. */
    @NotNull CompletableFuture<Optional<String>> serverOf(@NotNull UUID player);

    /**
     * The staff on this server who are on duty. Main thread only.
     *
     * @param tier only staff of this tier, when given
     */
    @NotNull Set<UUID> onlineStaffHere(@NotNull Optional<String> tier);

    /** Whether a staff member is taking tickets. Answered from memory. */
    boolean isOnDuty(@NotNull UUID staff);

    @NotNull TranscriptWriter transcriptWriter();

    @NotNull ChatReturnApi chatReturn();

    /** The resolver every part of Tickers uses. */
    @NotNull NameResolverApi names();

    /**
     * Puts another source of names in front of Tickers' own. Whatever it cannot answer, or fails
     * to answer, Tickers still answers from the players it has seen join.
     *
     * @return the resolver that was in use; pass it back here to undo the change
     */
    @NotNull NameResolverApi replaceNames(@NotNull NameResolverApi resolver);

    @NotNull CompletableFuture<QueueCounts> queueCounts();

    @NotNull CompletableFuture<StaffNumbers> staffNumbers(@NotNull UUID staff);

    /** The staff who finished the most tickets, best first. */
    @NotNull CompletableFuture<List<LeaderboardEntry>> leaderboard(int count);
}
