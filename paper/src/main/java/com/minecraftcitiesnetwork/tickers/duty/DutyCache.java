package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;

/**
 * This server's copy of who is off duty, so that alerts and presence can ask without touching
 * the database. Loaded from the database and kept current by duty messages from every server.
 * Safe from any thread.
 */
public final class DutyCache {

    /** How many times one load reads the database before leaving it to the next load. */
    static final int MAX_READS = 3;

    private final Clock clock;
    /** Never changed in place: a reader always sees a whole copy. */
    private volatile Map<UUID, Instant> offUntil = Map.of();
    /** How many duty messages have been applied. Guarded by this. */
    private long applied;

    public DutyCache(@NotNull Clock clock) {
        this.clock = clock;
    }

    /**
     * Replaces the whole copy with what the database holds. Until the new copy is whole, readers
     * see the old one.
     *
     * <p>If a duty message arrives while the database is being read, what was read may be older
     * than the message, so it is read again: a message is sent after its change is saved, so the
     * next read has it. That also puts right two messages that arrived in the wrong order. Should
     * messages keep arriving, the copy is left as it is, with all of them applied.
     *
     * <p>A change this server only learns of here was never announced to it, so a staff member put
     * on or off duty by someone else is not told. Their presence follows with the next heartbeat.
     *
     * @param read blocking: everyone off duty and until when
     */
    public void load(@NotNull Supplier<Map<UUID, Instant>> read) {
        for (int attempt = 0; attempt < MAX_READS; attempt++) {
            long before;
            synchronized (this) {
                before = this.applied;
            }
            Map<UUID, Instant> loaded = Map.copyOf(read.get());
            synchronized (this) {
                if (this.applied == before) {
                    this.offUntil = loaded;
                    return;
                }
            }
        }
    }

    public synchronized void apply(@NotNull DutyMessage message) {
        Map<UUID, Instant> changed = new HashMap<>(this.offUntil);
        message.offUntil().ifPresentOrElse(until -> changed.put(message.staff(), until),
                () -> changed.remove(message.staff()));
        this.offUntil = Map.copyOf(changed);
        this.applied++;
    }

    /** Time off that has run out counts as on duty, even before the sweeper has ended it. */
    public boolean isOnDuty(@NotNull UUID staff) {
        Instant until = this.offUntil.get(staff);
        return until == null || !until.isAfter(this.clock.instant());
    }
}
