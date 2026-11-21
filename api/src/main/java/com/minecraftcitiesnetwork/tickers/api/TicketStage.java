package com.minecraftcitiesnetwork.tickers.api;

/** Where a ticket is in its life. Every ticket type follows the same stages. */
public enum TicketStage {

    /** In the queue, not yet claimed. */
    WAITING,
    /** A staff member's own ticket, paused while they handle someone else's. */
    SUSPENDED,
    /** Claimed by a lead, possibly with helpers. */
    IN_PROGRESS,
    /** In progress, but the owner or the lead is away and the grace period is running. */
    ON_HOLD,
    /** Closed by staff, waiting for the owner to rate it. */
    AWAITING_FEEDBACK,
    /** Over: rated, dismissed, cancelled, rejected, dropped or removed. */
    FINISHED;

    public boolean isOpen() {
        return this != FINISHED;
    }
}
