package com.minecraftcitiesnetwork.tickers.collab;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Who a lead could escalate their ticket to. */
public sealed interface EscalationOptions {

    /**
     * @param tier       the tier the ticket would go up to
     * @param candidates staff of that tier who are free to take it; empty when none are
     */
    record Available(@NotNull Ticket ticket, @NotNull Tier tier,
                     @NotNull List<EscalationCandidate> candidates) implements EscalationOptions {

        public Available {
            candidates = List.copyOf(candidates);
        }
    }

    record NotLeading() implements EscalationOptions {
    }

    /** The lead is in the top tier, or no tiers are set up. */
    record NoHigherTier() implements EscalationOptions {
    }

    /** Who is online cannot be found out right now, because Redis is unreachable. */
    record Unavailable() implements EscalationOptions {
    }
}
