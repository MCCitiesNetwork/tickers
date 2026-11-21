package com.minecraftcitiesnetwork.tickers.storage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Vendor-neutral contract for the Ticket table. The SQL lives on the vendor sub-interface. */
public interface TicketMapper {

    /** Inserts the ticket; the generated id is written into {@code holder.id}. */
    void insert(@NotNull TicketEntity ticket, @NotNull IdHolder holder);

    @NotNull Optional<TicketEntity> selectById(long id);

    /**
     * Reads a ticket's stage and locks its row until the transaction ends. For changes that do not
     * move the stage, such as a transfer: a finish running at the same time must wait, or it
     * would not see the handler rows this transaction adds.
     */
    @NotNull Optional<String> lockStage(long id);

    /**
     * Conditional stage change: the single statement that decides who wins a race.
     *
     * @return rows changed: 1 means this call won, 0 means the ticket was not in an expected stage
     */
    int updateStage(long id, @NotNull List<String> expectedStages, @NotNull String newStage);

    /**
     * Moves a waiting ticket to in progress, unless the claimant owns it.
     *
     * @return rows changed: 1 means claimed, 0 means not waiting or the claimant's own ticket
     */
    int claim(long id, @NotNull UUID staffUuid);

    /** Tickets in the given stages, oldest first, optionally filtered by category and type. */
    @NotNull List<TicketEntity> selectQueue(@NotNull List<String> stages, @Nullable String category,
                                            @Nullable String type, int offset, int limit);

    int countQueue(@NotNull List<String> stages, @Nullable String category, @Nullable String type);

    int countByStage(@NotNull String stage);

    /** The 1-based place in the queue: waiting and suspended tickets ahead of this one, plus one. */
    int positionOf(long id);

    @NotNull Optional<TicketEntity> selectOpenByOwnerAndType(@NotNull UUID ownerUuid, @NotNull String type);

    @NotNull List<TicketEntity> selectOpenByOwner(@NotNull UUID ownerUuid);

    /** The open ticket holding a limit key, which is what a duplicate-key error collided with. */
    @NotNull Optional<TicketEntity> selectOpenByLimitKey(@NotNull String limitKey);
}
