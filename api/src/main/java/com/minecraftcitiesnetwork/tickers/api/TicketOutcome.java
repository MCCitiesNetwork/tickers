package com.minecraftcitiesnetwork.tickers.api;

/** How a finished ticket ended. */
public enum TicketOutcome {
    /** Closed by its handler as resolved. */
    RESOLVED,
    CANCELLED,
    REJECTED,
    DROPPED,
    REMOVED
}
