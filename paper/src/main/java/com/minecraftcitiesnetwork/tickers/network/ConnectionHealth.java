package com.minecraftcitiesnetwork.tickers.network;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;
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
    /** Guarded by this. */
    private boolean connectedBefore;

    /** @param nanoTime a clock that only moves forward; {@code System::nanoTime} in production */
    ConnectionHealth(@NotNull LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * The writers are synchronized so that a connection reported late cannot undo a close.
     *
     * @param otherEndUp how long the other end had been running when this connection was made. It
     *                   counts the first time only: nothing has gone wrong that this end knows of,
     *                   so the other end has been steady for as long as it has been up. After a
     *                   break it does not count, since whatever broke this connection may have
     *                   broken everyone else's.
     */
    synchronized void connected(@NotNull Duration otherEndUp) {
        if (this.closed) {
            return;
        }
        long credit = this.connectedBefore ? 0 : otherEndUp.toNanos();
        this.connectedBefore = true;
        this.steadySinceNanos = this.nanoTime.getAsLong() - credit;
    }

    synchronized void disconnected() {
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
