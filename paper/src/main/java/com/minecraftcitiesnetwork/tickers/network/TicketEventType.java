package com.minecraftcitiesnetwork.tickers.network;

/** What happened to a ticket. Each has a matching event in the api module. */
public enum TicketEventType {
    OPENED,
    CLAIMED,
    CANCELLED,
    REJECTED,
    DROPPED,
    CLOSED
}
