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
        Assertions.assertEquals(Optional.empty(), this.health.steadyFor());
    }

    @Test
    void theDurationCountsFromTheMomentItConnected() {
        this.health.connected(() -> Duration.ZERO);
        this.nanos.addAndGet(Duration.ofSeconds(7).toNanos());

        Assertions.assertTrue(this.health.healthy());
        Assertions.assertEquals(Optional.of(Duration.ofSeconds(7)), this.health.steadyFor());
    }

    @Test
    void aDroppedConnectionHasNoDuration() {
        this.health.connected(() -> Duration.ZERO);
        this.health.disconnected();

        Assertions.assertFalse(this.health.healthy());
        Assertions.assertEquals(Optional.empty(), this.health.steadyFor());
    }

    @Test
    void aReconnectionStartsTheDurationAgain() {
        this.health.connected(() -> Duration.ZERO);
        this.nanos.addAndGet(Duration.ofMinutes(10).toNanos());
        this.health.disconnected();
        this.health.connected(() -> Duration.ZERO);
        this.nanos.addAndGet(Duration.ofSeconds(2).toNanos());

        Assertions.assertEquals(Optional.of(Duration.ofSeconds(2)), this.health.steadyFor());
    }

    @Test
    void aConnectionReportedAfterClosingIsIgnored() {
        this.health.connected(() -> Duration.ZERO);
        this.health.close();
        // A subscription that was still connecting when the plugin stopped reports in late.
        this.health.connected(() -> Duration.ZERO);

        Assertions.assertFalse(this.health.healthy());
        Assertions.assertEquals(Optional.empty(), this.health.steadyFor());
    }

    @Test
    void theFirstConnectionCountsHowLongTheOtherEndHadAlreadyBeenUp() {
        // A server that has only just started finds a Redis the rest of the network has used all day.
        this.health.connected(() -> Duration.ofHours(3));
        this.nanos.addAndGet(Duration.ofSeconds(1).toNanos());

        Assertions.assertEquals(Optional.of(Duration.ofHours(3).plusSeconds(1)), this.health.steadyFor());
    }

    @Test
    void aReconnectionCountsOnlyFromItselfAndDoesNotAsk() {
        this.health.connected(() -> Duration.ZERO);
        this.health.disconnected();
        // Whatever cut this server off may have cut the others off too, however long Redis has been up.
        this.health.connected(() -> {
            throw new AssertionError("asked how long the other end has been up");
        });
        this.nanos.addAndGet(Duration.ofSeconds(2).toNanos());

        Assertions.assertEquals(Optional.of(Duration.ofSeconds(2)), this.health.steadyFor());
    }

    @Test
    void aFirstConnectionThatComesAfterFailedAttemptsCountsOnlyFromItself() {
        // Redis was up all along but could not be reached: by now nobody may be listed in it.
        this.health.disconnected();
        this.health.connected(() -> Duration.ofHours(3));
        this.nanos.addAndGet(Duration.ofSeconds(2).toNanos());

        Assertions.assertEquals(Optional.of(Duration.ofSeconds(2)), this.health.steadyFor());
    }
}
