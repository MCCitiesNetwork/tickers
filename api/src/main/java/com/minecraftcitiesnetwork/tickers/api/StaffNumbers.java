package com.minecraftcitiesnetwork.tickers.api;

import java.util.OptionalLong;
import org.jetbrains.annotations.NotNull;

/**
 * One staff member's numbers.
 *
 * @param points their shop points; empty while the shop is off
 */
public record StaffNumbers(int resolved, int rejected, @NotNull OptionalLong points) {

    public int total() {
        return this.resolved + this.rejected;
    }
}
