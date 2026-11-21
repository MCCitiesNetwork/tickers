package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * This server's copy of who is off duty, so that alerts and presence can ask without touching
 * the database. Loaded when the server starts and kept current by duty messages from every
 * server. Safe from any thread.
 */
public final class DutyCache {

    private final Map<UUID, Instant> offUntil = new ConcurrentHashMap<>();
    private final Clock clock;

    public DutyCache(@NotNull Clock clock) {
        this.clock = clock;
    }

    /** Replaces the whole copy with what the database holds. */
    public void load(@NotNull Map<UUID, Instant> offDuty) {
        this.offUntil.clear();
        this.offUntil.putAll(offDuty);
    }

    public void apply(@NotNull DutyMessage message) {
        message.offUntil().ifPresentOrElse(until -> this.offUntil.put(message.staff(), until),
                () -> this.offUntil.remove(message.staff()));
    }

    /** Time off that has run out counts as on duty, even before the sweeper has ended it. */
    public boolean isOnDuty(@NotNull UUID staff) {
        Instant until = this.offUntil.get(staff);
        return until == null || !until.isAfter(this.clock.instant());
    }
}
