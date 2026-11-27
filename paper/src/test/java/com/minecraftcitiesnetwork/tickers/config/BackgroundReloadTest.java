package com.minecraftcitiesnetwork.tickers.config;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BackgroundReloadTest {

    /** What has been handed to the background and to the main thread, not yet run. */
    private final List<Runnable> background = new ArrayList<>();
    private final List<Runnable> mainThread = new ArrayList<>();
    private final BackgroundReload reloads = new BackgroundReload(this.background::add, this.mainThread::add);
    private final AtomicReference<String> settings = new AtomicReference<>("old");

    @Test
    void theFileIsReadInTheBackgroundAndTheResultAppliedOnTheMainThread() {
        CompletableFuture<Void> done = this.reloads.reload(() -> "new", this.settings::set);

        // Nothing is read where reload was called, which is the main thread.
        Assertions.assertEquals("old", this.settings.get());
        this.background.removeFirst().run();
        Assertions.assertEquals("old", this.settings.get());
        Assertions.assertFalse(done.isDone());

        this.mainThread.removeFirst().run();
        Assertions.assertEquals("new", this.settings.get());
        Assertions.assertTrue(done.isDone());
    }

    @Test
    void aReadThatFailsKeepsWhatWasInForceAndFailsWithItsCause() {
        IllegalStateException broken = new IllegalStateException("config.yml: bad indentation");

        CompletableFuture<Void> done = this.reloads.reload(() -> {
            throw broken;
        }, this.settings::set);
        this.background.removeFirst().run();

        Assertions.assertEquals("old", this.settings.get());
        Assertions.assertTrue(this.mainThread.isEmpty());
        Assertions.assertSame(broken, Assertions.assertThrows(CompletionException.class, done::join).getCause());
    }

    @Test
    void aSecondReloadDoesNotReadTheFileUntilTheFirstHasBeenReadAndPutInForce() {
        // Reading can also write: a missing file is put back from the defaults. Two at once could
        // have one read the file while the other was half-way through writing it.
        CompletableFuture<Void> older = this.reloads.reload(() -> "first edit", this.settings::set);
        CompletableFuture<Void> newer = this.reloads.reload(() -> "second edit", this.settings::set);

        Assertions.assertEquals(1, this.background.size());
        this.background.removeFirst().run();
        // Not read yet: on a pool of several threads it could finish, and be put in force, first.
        Assertions.assertTrue(this.background.isEmpty());
        this.mainThread.removeFirst().run();
        Assertions.assertEquals("first edit", this.settings.get());
        this.background.removeFirst().run();
        this.mainThread.removeFirst().run();

        // In the order asked for, so the last asked for is the one left in force.
        Assertions.assertEquals("second edit", this.settings.get());
        Assertions.assertTrue(older.isDone());
        Assertions.assertTrue(newer.isDone());
    }

    @Test
    void aReadThatFailsDoesNotHoldUpTheNextReload() {
        this.reloads.reload(() -> {
            throw new IllegalStateException("config.yml: bad indentation");
        }, this.settings::set);
        CompletableFuture<Void> fixed = this.reloads.reload(() -> "fixed", this.settings::set);

        this.background.removeFirst().run();
        this.background.removeFirst().run();
        this.mainThread.removeFirst().run();

        Assertions.assertEquals("fixed", this.settings.get());
        Assertions.assertTrue(fixed.isDone());
    }

    @Test
    void applyingThatFailsFailsTheReload() {
        IllegalStateException broken = new IllegalStateException("could not reschedule");

        CompletableFuture<Void> done = this.reloads.reload(() -> "new", value -> {
            throw broken;
        });
        this.background.removeFirst().run();
        this.mainThread.removeFirst().run();

        Assertions.assertSame(broken, Assertions.assertThrows(CompletionException.class, done::join).getCause());
    }
}
