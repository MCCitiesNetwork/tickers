package com.minecraftcitiesnetwork.tickers.shop;

/** What happened when an admin added or removed a staff member's points. */
public sealed interface AdjustResult {

    record Adjusted(long balanceAfter) implements AdjustResult {
    }

    /** Removing that many would take the balance below zero, so nothing was changed. */
    record WouldGoNegative(long balance) implements AdjustResult {
    }
}
