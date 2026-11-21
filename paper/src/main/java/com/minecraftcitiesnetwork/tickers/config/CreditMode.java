package com.minecraftcitiesnetwork.tickers.config;

/** Who a ticket's rating and points count for when several staff worked on it. */
public enum CreditMode {
    /** Everyone who worked on it: the lead, helpers, and earlier leads. */
    ALL_HANDLERS,
    /** Only the staff member leading it when it was closed. */
    LEAD_ONLY
}
