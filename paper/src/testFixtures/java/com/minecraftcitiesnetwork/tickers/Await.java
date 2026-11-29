package com.minecraftcitiesnetwork.tickers;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.NotNull;

/** Waits in a test for something another thread does. */
public final class Await {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final long STEP_MILLIS = 20;

    private Await() {
    }

    /**
     * Waits until the condition holds, for ten seconds at most.
     *
     * @return whether it came to hold, for the test to assert
     */
    public static boolean until(@NotNull BooleanSupplier condition) {
        long deadline = System.nanoTime() + LIMIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                return false;
            }
            try {
                Thread.sleep(STEP_MILLIS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }
}
