package com.minecraftcitiesnetwork.tickers.api;

/** How a finished ticket ended. */
public enum TicketOutcome {
    RATED_UP,
    RATED_DOWN,
    /** Resolved, but the owner gave no rating. */
    UNRATED,
    CANCELLED,
    REJECTED,
    DROPPED,
    REMOVED
}
