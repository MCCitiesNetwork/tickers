package com.minecraftcitiesnetwork.tickers.stats;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** How many tickets a staff member has finished since their last stats reset. */
public record StaffStats(@NotNull UUID staff, int resolved, int rejected) {

    public int total() {
        return this.resolved + this.rejected;
    }
}
