package com.minecraftcitiesnetwork.tickers;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LoggedTasksTest {

    private final RecordingLog log = new RecordingLog();
    private final LoggedTasks tasks = new LoggedTasks(Runnable::run, this.log.logger());
    private final IllegalStateException broken = new IllegalStateException("database down");

    private <T> T fail() {
        throw this.broken;
    }

    @Test
    void workThatSucceedsGivesItsResultAndLogsNothing() {
        Assertions.assertEquals(7, this.tasks.supply("count", () -> 7).join());
        Assertions.assertTrue(this.log.records().isEmpty());
    }

    @Test
    void workThatFailsIsLoggedWithItsCauseAndTheFutureStillFails() {
        CompletableFuture<Integer> result = this.tasks.supply("count the queue", this::fail);

        Assertions.assertTrue(result.isCompletedExceptionally());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertTrue(this.log.records().getFirst().getMessage().startsWith("Could not count the queue."));
        Assertions.assertSame(this.broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void workWithNoResultIsRunAndLoggedTheSameWay() {
        AtomicInteger ran = new AtomicInteger();

        this.tasks.run("store a profile", ran::incrementAndGet).join();
        CompletableFuture<Void> failed = this.tasks.run("store a profile", this::fail);

        Assertions.assertEquals(1, ran.get());
        Assertions.assertTrue(failed.isCompletedExceptionally());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
    }

    @Test
    void theSameWorkFailingAgainAndAgainIsLoggedOnceUntilItWorks() {
        this.tasks.supply("count the queue", this::fail);
        this.tasks.supply("count the queue", this::fail);
        this.tasks.supply("count the queue", this::fail);
        Assertions.assertEquals(1, this.log.records().size());

        this.tasks.supply("count the queue", () -> 7).join();
        this.tasks.supply("count the queue", this::fail);
        Assertions.assertEquals(2, this.log.records().size());
    }

    @Test
    void differentWorkFailingIsLoggedEachForItself() {
        this.tasks.supply("count the queue", this::fail);
        this.tasks.supply("store a profile", this::fail);

        Assertions.assertEquals(2, this.log.records().size());
    }

    @Test
    void aFailureAlreadyLoggedIsNotLoggedAgainByWhoeverHandlesTheFuture() {
        CompletableFuture<Integer> result = this.tasks.supply("count the queue", this::fail);

        result.exceptionally(thrown -> {
            LoggedTasks.logUnlessLogged(this.log.logger(), "answer a command", thrown);
            return 0;
        }).join();

        Assertions.assertEquals(1, this.log.records().size());
    }

    @Test
    void aFailureInWhatIsDoneWithTheAnswerIsLoggedByWhoeverHandlesTheFuture() {
        IllegalStateException replyBroken = new IllegalStateException("could not build the reply");

        this.tasks.supply("count the queue", () -> 7).thenApply(count -> {
            throw replyBroken;
        }).exceptionally(thrown -> {
            LoggedTasks.logUnlessLogged(this.log.logger(), "answer a command", thrown);
            return null;
        }).join();

        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertEquals("Could not answer a command.", this.log.records().getFirst().getMessage());
        Assertions.assertSame(replyBroken, this.log.records().getFirst().getThrown());
    }

    @Test
    void theOriginalFailureCanStillBeFoundBehindTheMark() {
        CompletableFuture<Integer> result = this.tasks.supply("count the queue", this::fail);

        Throwable seen = Assertions.assertThrows(CompletionException.class, result::join).getCause();

        Assertions.assertInstanceOf(LoggedFailure.class, seen);
        Assertions.assertSame(this.broken, seen.getCause());
    }

    @Test
    void aFutureMadeElsewhereCanBeWatchedTheSameWay() {
        CompletableFuture<Integer> elsewhere = CompletableFuture.failedFuture(this.broken);

        CompletableFuture<Integer> watched = this.tasks.watch("select a ticket", elsewhere);

        Assertions.assertTrue(watched.isCompletedExceptionally());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
    }

    @Test
    void aChainWhoseEarlierStepAlreadyLoggedItsFailureIsNotLoggedAgain() {
        CompletableFuture<Integer> lookup = this.tasks.supply("look up a player by name", this::fail);

        CompletableFuture<Integer> select = this.tasks.watch("select a ticket", lookup.thenApply(found -> found + 1));

        Assertions.assertTrue(select.isCompletedExceptionally());
        Assertions.assertEquals(1, this.log.records().size());
    }

    @Test
    void guardedWorkRunsNowAndIsLoggedIfItThrowsWithoutThrowingOn() {
        AtomicInteger ran = new AtomicInteger();

        this.tasks.guard("apply effects", ran::incrementAndGet);
        this.tasks.guard("apply effects", this::fail);

        Assertions.assertEquals(1, ran.get());
        Assertions.assertEquals(List.of(Level.SEVERE), this.log.levels());
        Assertions.assertSame(this.broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void theCauseOfAWrappedFailureIsWhatWasThrown() {
        Assertions.assertSame(this.broken, LoggedTasks.cause(new CompletionException(this.broken)));
    }

    @Test
    void aFailureThatIsNotWrappedIsItsOwnCause() {
        CompletionException bare = new CompletionException("no cause", null);

        Assertions.assertSame(this.broken, LoggedTasks.cause(this.broken));
        Assertions.assertSame(bare, LoggedTasks.cause(bare));
    }
}
