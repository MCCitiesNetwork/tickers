package com.minecraftcitiesnetwork.tickers.network;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whether a connection is up, and for how long what is at the other end can be taken to have been
 * steady. Both facts are one field, so a reader on another thread can never pair "connected" with
 * the time of an earlier connection. Once closed it stays down.
 */
final class ConnectionHealth {

    private final LongSupplier nanoTime;
    /** The clock's reading from which the connection counts as steady; null while it is down. */
    private volatile @Nullable Long steadySinceNanos;
    /** Guarded by this. */
    private boolean closed;
    /** Whether it has ever been down or failed to come up. Guarded by this. */
    private boolean disturbed;

    /** @param nanoTime a clock that only moves forward; {@code System::nanoTime} in production */
    ConnectionHealth(@NotNull LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * The writers are synchronized so that a connection reported late cannot undo a close. Called
     * by one thread, the one that keeps the connection.
     *
     * @param otherEndUp how long the other end has been running. It is asked, and counts, only
     *                   when this is the first attempt and it worked: nothing has gone wrong that
     *                   this end knows of, so the other end has been steady for as long as it has
     *                   been up. After a break or a failed attempt it does not count, since
     *                   whatever kept this end away may have kept everyone else away too.
     */
    void connected(@NotNull Supplier<Duration> otherEndUp) {
        boolean undisturbed;
        synchronized (this) {
            if (this.closed) {
                return;
            }
            undisturbed = !this.disturbed;
        }
        // Not under the lock: asking can take as long as a network timeout.
        long credit = undisturbed ? otherEndUp.get().toNanos() : 0;
        synchronized (this) {
            if (!this.closed) {
                this.steadySinceNanos = this.nanoTime.getAsLong() - credit;
            }
        }
    }

    /** The connection dropped, or an attempt to make it failed. */
    synchronized void disconnected() {
        this.disturbed = true;
        this.steadySinceNanos = null;
    }

    /** For good: nothing reported afterwards counts. */
    synchronized void close() {
        this.closed = true;
        this.steadySinceNanos = null;
    }

    boolean healthy() {
        return this.steadySinceNanos != null;
    }

    /** How long it has been steady without a break; empty while it is not connected. */
    @NotNull Optional<Duration> steadyFor() {
        Long steadySince = this.steadySinceNanos;
        return steadySince == null ? Optional.empty()
                : Optional.of(Duration.ofNanos(this.nanoTime.getAsLong() - steadySince));
    }
}
