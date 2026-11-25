package com.minecraftcitiesnetwork.tickers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OneAtATimeTest {

    private final OneAtATime guard = new OneAtATime();
    private final List<Runnable> queued = new ArrayList<>();
    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void workIsNotQueuedWhileTheLastIsStillWaitingOrRunning() {
        Assertions.assertTrue(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));
        Assertions.assertFalse(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));
        Assertions.assertFalse(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));

        Assertions.assertEquals(1, this.queued.size());
    }

    @Test
    void theNextIsQueuedOnceTheLastHasFinished() {
        this.guard.runOn(this.queued::add, this.runs::incrementAndGet);
        this.queued.removeFirst().run();

        Assertions.assertTrue(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));
        this.queued.removeFirst().run();
        Assertions.assertEquals(2, this.runs.get());
    }

    @Test
    void workThatThrowsDoesNotBlockTheNext() {
        this.guard.runOn(this.queued::add, () -> {
            throw new IllegalStateException("broken");
        });
        Assertions.assertThrows(IllegalStateException.class, this.queued.removeFirst()::run);

        Assertions.assertTrue(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));
    }

    @Test
    void workThatCouldNotBeQueuedDoesNotBlockTheNext() {
        // A pool refuses work while the plugin is shutting down.
        Assertions.assertFalse(this.guard.runOn(task -> {
            throw new RejectedExecutionException("shut down");
        }, this.runs::incrementAndGet));

        Assertions.assertTrue(this.guard.runOn(this.queued::add, this.runs::incrementAndGet));
    }
}
