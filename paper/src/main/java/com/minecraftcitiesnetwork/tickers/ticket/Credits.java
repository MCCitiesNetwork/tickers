package com.minecraftcitiesnetwork.tickers.ticket;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Who was credited with a finished ticket, and what they earned for it.
 *
 * @param staff      everyone credited; empty when the ticket earned nobody credit
 * @param pointsEach the shop points each of them earned; 0 when the shop is off
 * @param balances   each earner's balance afterwards; empty when no points were earned
 */
public record Credits(@NotNull List<UUID> staff, long pointsEach, @NotNull Map<UUID, Long> balances) {

    private static final Credits NONE = new Credits(List.of(), 0, Map.of());

    public Credits {
        staff = List.copyOf(staff);
        balances = Map.copyOf(balances);
    }

    public static @NotNull Credits none() {
        return NONE;
    }
}
