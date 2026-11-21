package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Vendor-neutral contract for the TicketCredit table: who is credited with each closed ticket. */
public interface TicketCreditMapper {

    void insert(long ticketId, @NotNull UUID staffUuid, @NotNull String role);

    /** The staff credited with a ticket. */
    @NotNull List<UUID> selectStaff(long ticketId);

    /**
     * Records the owner's answer on every credit row of the ticket.
     *
     * @param rating UP, DOWN, or null when the owner gave no rating
     */
    int rate(long ticketId, @Nullable String rating, @NotNull Instant ratedTime);

    /** How many of a staff member's credits carry this rating, counting only those since their last reset. */
    int countRated(@NotNull UUID staffUuid, @NotNull String rating);

    /** Staff with at least one rating since their reset: most thumbs up first, then the better satisfaction. */
    @NotNull List<StaffCountsEntity> leaderboard(int limit);
}
