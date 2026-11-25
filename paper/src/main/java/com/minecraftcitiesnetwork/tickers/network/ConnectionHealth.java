package com.minecraftcitiesnetwork.tickers.network;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whether a connection is up, and since when. Both facts are one field, so a reader on another
 * thread can never pair "connected" with the time of an earlier connection. Once closed it stays
 * down.
 */
final class ConnectionHealth {

    private final LongSupplier nanoTime;
    /** The clock's reading when the connection came up; null while it is down. */
    private volatile @Nullable Long connectedAtNanos;
    /** Guarded by this. */
    private boolean closed;

    /** @param nanoTime a clock that only moves forward; {@code System::nanoTime} in production */
    ConnectionHealth(@NotNull LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    // The writers are synchronized so that a connection reported late cannot undo a close.
    synchronized void connected() {
        if (!this.closed) {
            this.connectedAtNanos = this.nanoTime.getAsLong();
        }
    }

    synchronized void disconnected() {
        this.connectedAtNanos = null;
    }

    /** For good: nothing reported afterwards counts. */
    synchronized void close() {
        this.closed = true;
        this.connectedAtNanos = null;
    }

    boolean healthy() {
        return this.connectedAtNanos != null;
    }

    /** How long it has been connected without a break; empty while it is not. */
    @NotNull Optional<Duration> healthyFor() {
        Long connectedAt = this.connectedAtNanos;
        return connectedAt == null ? Optional.empty()
                : Optional.of(Duration.ofNanos(this.nanoTime.getAsLong() - connectedAt));
    }
}
