package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketCredit table: who is credited with each finished ticket. */
public interface TicketCreditMapper {

    /** @param kind RESOLVED or REJECTED */
    void insert(long ticketId, @NotNull UUID staffUuid, @NotNull String role, @NotNull String kind,
                @NotNull Instant creditedTime);

    /** The staff credited with a ticket. */
    @NotNull List<UUID> selectStaff(long ticketId);

    /** How many of a staff member's credits are of this kind, counting only those since their last reset. */
    int countKind(@NotNull UUID staffUuid, @NotNull String kind);

    /** Staff with at least one credit since their reset: the highest total first, then the most resolved. */
    @NotNull List<StaffCountsEntity> leaderboard(int limit);
}
