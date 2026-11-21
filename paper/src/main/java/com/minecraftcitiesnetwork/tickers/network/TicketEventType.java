package com.minecraftcitiesnetwork.tickers.network;

/** What happened to a ticket. Each has a matching event in the api module. */
public enum TicketEventType {
    OPENED,
    CLAIMED,
    CANCELLED,
    REJECTED,
    DROPPED,
    CLOSED,
    /** A staff member earned shop points for a ticket. One event per earner. */
    POINTS_EARNED
}
