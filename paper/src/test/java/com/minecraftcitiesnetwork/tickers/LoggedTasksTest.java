package com.minecraftcitiesnetwork.tickers;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.logging.Level;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LoggedTasksTest {

    private final RecordingLog log = new RecordingLog();
    private final LoggedTasks tasks = new LoggedTasks(Runnable::run, this.log.logger());

    @Test
    void workThatSucceedsGivesItsResultAndLogsNothing() {
        Assertions.assertEquals(7, this.tasks.supply("count", () -> 7).join());
        Assertions.assertTrue(this.log.records().isEmpty());
    }

    @Test
    void workThatFailsIsLoggedOnceWithItsCauseAndTheFutureStillFails() {
        IllegalStateException broken = new IllegalStateException("database down");

        CompletableFuture<Integer> result = this.tasks.supply("count the queue", () -> {
            throw broken;
        });

        Assertions.assertTrue(result.isCompletedExceptionally());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertEquals("Could not count the queue.", this.log.records().getFirst().getMessage());
        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void theCauseOfAWrappedFailureIsWhatWasThrown() {
        IllegalStateException broken = new IllegalStateException("database down");

        Assertions.assertSame(broken, LoggedTasks.cause(new CompletionException(broken)));
    }

    @Test
    void aFailureThatIsNotWrappedIsItsOwnCause() {
        IllegalStateException broken = new IllegalStateException("database down");
        CompletionException bare = new CompletionException("no cause", null);

        Assertions.assertSame(broken, LoggedTasks.cause(broken));
        Assertions.assertSame(bare, LoggedTasks.cause(bare));
    }
}
