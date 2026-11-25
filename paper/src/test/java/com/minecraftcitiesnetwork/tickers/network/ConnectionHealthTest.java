package com.minecraftcitiesnetwork.tickers.network;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ConnectionHealthTest {

    private final AtomicLong nanos = new AtomicLong(5_000_000_000L);
    private final ConnectionHealth health = new ConnectionHealth(this.nanos::get);

    @Test
    void beforeTheFirstConnectionItIsNotHealthyAndHasNoDuration() {
        Assertions.assertFalse(this.health.healthy());
        Assertions.assertEquals(Optional.empty(), this.health.healthyFor());
    }

    @Test
    void theDurationCountsFromTheMomentItConnected() {
        this.health.connected();
        this.nanos.addAndGet(Duration.ofSeconds(7).toNanos());

        Assertions.assertTrue(this.health.healthy());
        Assertions.assertEquals(Optional.of(Duration.ofSeconds(7)), this.health.healthyFor());
    }

    @Test
    void aDroppedConnectionHasNoDuration() {
        this.health.connected();
        this.health.disconnected();

        Assertions.assertFalse(this.health.healthy());
        Assertions.assertEquals(Optional.empty(), this.health.healthyFor());
    }

    @Test
    void aReconnectionStartsTheDurationAgain() {
        this.health.connected();
        this.nanos.addAndGet(Duration.ofMinutes(10).toNanos());
        this.health.disconnected();
        this.health.connected();
        this.nanos.addAndGet(Duration.ofSeconds(2).toNanos());

        Assertions.assertEquals(Optional.of(Duration.ofSeconds(2)), this.health.healthyFor());
    }

    @Test
    void aConnectionReportedAfterClosingIsIgnored() {
        this.health.connected();
        this.health.close();
        // A subscription that was still connecting when the plugin stopped reports in late.
        this.health.connected();

        Assertions.assertFalse(this.health.healthy());
        Assertions.assertEquals(Optional.empty(), this.health.healthyFor());
    }
}
