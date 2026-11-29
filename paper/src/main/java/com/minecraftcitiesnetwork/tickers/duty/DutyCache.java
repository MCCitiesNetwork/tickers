package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
    /** Whether a load is under way. Guarded by this. */
    private boolean loading;
    /** The messages applied since the read under way began; empty while no load is. Guarded by this. */
    private final List<DutyMessage> sinceRead = new ArrayList<>();

    public DutyCache(@NotNull Clock clock) {
        this.clock = clock;
    }

    /**
     * Replaces the whole copy with what the database holds. Until the new copy is whole, readers
     * see the old one.
     *
     * <p>If a duty message arrives while the database is being read, what was read may be older
     * than the message, so it is read again: a message is sent after its change is saved, so the
     * next read has it. That also puts right two messages that arrived in the wrong order.
     *
     * <p>Should messages arrive during every read, the last read is taken with the messages that
     * arrived during it applied on top, in the order they came. Messages carry no version, so one
     * of them can be older than what was read: a change saved before the read began, whose message
     * arrived late, is then put back over a newer change to the same staff member that the read
     * already held. That takes two servers changing one staff member's duty, the earlier change's
     * message arriving after the last read began, and messages arriving during every read before
     * it. The copy is then wrong for that staff member until the next load, a minute later.
     *
     * <p>A change this server only learns of here was never announced to it, so a staff member put
     * on or off duty by someone else is not told. Their presence follows with the next heartbeat.
     *
     * <p>One load at a time.
     *
     * @param read blocking: everyone off duty and until when
     */
    public void load(@NotNull Supplier<Map<UUID, Instant>> read) {
        try {
            for (int attempt = 1; attempt <= MAX_READS; attempt++) {
                synchronized (this) {
                    this.loading = true;
                    this.sinceRead.clear();
                }
                Map<UUID, Instant> loaded = read.get();
                synchronized (this) {
                    if (this.sinceRead.isEmpty() || attempt == MAX_READS) {
                        Map<UUID, Instant> current = new HashMap<>(loaded);
                        this.sinceRead.forEach(message -> put(current, message));
                        this.offUntil = Map.copyOf(current);
                        return;
                    }
                }
            }
        } finally {
            synchronized (this) {
                this.loading = false;
                this.sinceRead.clear();
            }
        }
    }

    public synchronized void apply(@NotNull DutyMessage message) {
        Map<UUID, Instant> changed = new HashMap<>(this.offUntil);
        put(changed, message);
        this.offUntil = Map.copyOf(changed);
        if (this.loading) {
            this.sinceRead.add(message);
        }
    }

    private static void put(@NotNull Map<UUID, Instant> offUntil, @NotNull DutyMessage message) {
        message.offUntil().ifPresentOrElse(until -> offUntil.put(message.staff(), until),
                () -> offUntil.remove(message.staff()));
    }

    /** Time off that has run out counts as on duty, even before the sweeper has ended it. */
    public boolean isOnDuty(@NotNull UUID staff) {
        Instant until = this.offUntil.get(staff);
        return until == null || !until.isAfter(this.clock.instant());
    }
}
