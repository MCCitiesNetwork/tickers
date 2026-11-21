package com.minecraftcitiesnetwork.tickers.duty;

import java.time.Duration;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member's duty was changed. */
public sealed interface DutyResult {

    record OffDuty(@NotNull Duration duration, @NotNull Instant until) implements DutyResult {
    }

    record OnDuty() implements DutyResult {
    }

    record AlreadyOnDuty() implements DutyResult {
    }

    /** They are leading a ticket, and must close or drop it first. */
    record StillLeading() implements DutyResult {
    }

    /** @param input what was typed, as typed. Never parse it as MiniMessage. */
    record InvalidDuration(@NotNull String input) implements DutyResult {
    }
}
