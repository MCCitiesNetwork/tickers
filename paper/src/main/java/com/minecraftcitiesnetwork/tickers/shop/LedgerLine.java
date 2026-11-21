package com.minecraftcitiesnetwork.tickers.shop;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One change to a staff member's shop points.
 *
 * @param delta    points added, or taken when negative
 * @param ticketId the ticket that earned the points
 * @param rewardId the reward that was bought
 * @param actor    who made an adjustment; empty for the console, and for every other kind
 * @param note     why an adjustment was made
 */
public record LedgerLine(@NotNull UUID staff, long delta, @NotNull Kind kind, @NotNull Optional<Long> ticketId,
                         @NotNull Optional<String> rewardId, @NotNull Optional<UUID> actor,
                         @NotNull Optional<String> note, @NotNull Instant time) {

    public enum Kind {
        EARN_RESOLVE,
        EARN_REJECT,
        PURCHASE,
        ADJUST
    }
}
