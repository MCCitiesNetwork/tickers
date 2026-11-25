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
    void whenAnOlderReadFinishesLastTheNewerOneStaysInForce() {
        CompletableFuture<Void> older = this.reloads.reload(() -> "first edit", this.settings::set);
        CompletableFuture<Void> newer = this.reloads.reload(() -> "second edit", this.settings::set);

        // The second reload's read finishes first.
        this.background.get(1).run();
        this.background.get(0).run();
        this.mainThread.forEach(Runnable::run);

        Assertions.assertEquals("second edit", this.settings.get());
        Assertions.assertTrue(older.isDone());
        Assertions.assertTrue(newer.isDone());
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
