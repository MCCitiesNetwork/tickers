package com.minecraftcitiesnetwork.tickers.api;

/**
 * The network-wide ticket counts.
 *
 * @param inProgress    tickets someone is handling, including those on hold
 * @param finishedToday tickets finished since midnight in the configured time zone
 */
public record QueueCounts(int waiting, int inProgress, int finishedToday, int finishedTotal) {
}
