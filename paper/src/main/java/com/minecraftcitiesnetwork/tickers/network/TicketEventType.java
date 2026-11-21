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
    POINTS_EARNED,
    /** Put on hold: the owner or the lead left the network. */
    HELD,
    /** Still on hold. Tells whoever is waiting how long is left; no api event is fired for it. */
    HELD_REMINDER,
    /** Off hold: whoever was away came back. */
    RESUMED,
    /** Back in the queue: the hold ran out. */
    REQUEUED,
    SUSPENDED,
    UNSUSPENDED,
    /** Removed by staff, at whatever stage. */
    REMOVED
}
