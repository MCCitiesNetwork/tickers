package com.minecraftcitiesnetwork.tickers.ticket;

/**
 * Network-wide ticket counts.
 *
 * @param inProgress tickets being handled, including those on hold
 */
public record StatsResult(int waiting, int inProgress, int finishedToday, int finishedAllTime) {
}
