package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketHandler table: who is, or was, working on a ticket. */
public interface TicketHandlerMapper {

    void insert(long ticketId, @NotNull UUID staffUuid, @NotNull String role, @NotNull Instant joinedTime);

    /** The staff member leading the ticket right now. */
    @NotNull Optional<UUID> selectActiveLeadOf(long ticketId);

    /** The ticket the staff member is leading right now. */
    @NotNull Optional<Long> selectActiveLeadTicket(@NotNull UUID staffUuid);

    @NotNull List<TicketHandlerEntity> selectActiveOf(long ticketId);

    /**
     * Ends one staff member's part in a ticket, whatever their role.
     *
     * @return 1 when they were on it, 0 when they were not
     */
    int leave(long ticketId, @NotNull UUID staffUuid, @NotNull Instant leftTime);

    /** The tickets the staff member is helping on right now, oldest first. */
    @NotNull List<Long> selectActiveHelping(@NotNull UUID staffUuid);

    /** How many tickets the staff member is leading or helping on right now. */
    int countActiveBy(@NotNull UUID staffUuid);

    /** Every handler row of the ticket, past and present, oldest first. */
    @NotNull List<TicketHandlerEntity> selectAllOf(long ticketId);

    /**
     * Ends every active handler row of the ticket, which also releases its lead.
     *
     * @return rows changed
     */
    int closeAll(long ticketId, @NotNull Instant leftTime);
}
