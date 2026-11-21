package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the TicketFeedback table: closed tickets and their rating prompts. */
public interface TicketFeedbackMapper {

    void insert(long ticketId, @NotNull Instant closedTime, @NotNull UUID closedByUuid);

    /**
     * Tickets awaiting feedback, owned by one of these players, last prompted before the given
     * time or never. Must not be called with an empty collection.
     */
    @NotNull List<DuePromptEntity> selectDue(@NotNull Collection<UUID> owners, @NotNull Instant promptedBefore);

    int touchPrompt(long ticketId, @NotNull Instant when);

    /** The ticket this player closed feedback is awaited on, oldest first. */
    @NotNull Optional<Long> selectAwaitingOf(@NotNull UUID ownerUuid);
}
