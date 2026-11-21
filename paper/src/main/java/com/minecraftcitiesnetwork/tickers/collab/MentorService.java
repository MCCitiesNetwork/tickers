package com.minecraftcitiesnetwork.tickers.collab;

import com.minecraftcitiesnetwork.tickers.storage.MentorStore;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Setting up who mentors whom, in game. It is read from the database each time someone joins a
 * ticket, so a change takes effect on every server at once.
 *
 * <p>A returned future fails only for a broken database or similar; the cause is already logged.
 */
public final class MentorService {

    private final MentorStore store;
    private final Clock clock;
    private final Executor dbExecutor;
    private final Logger logger;

    public MentorService(@NotNull MentorStore store, @NotNull Clock clock, @NotNull Executor dbExecutor,
                         @NotNull Logger logger) {
        this.store = store;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
    }

    /**
     * @param by who set it up; empty for the console
     * @return whether it was added; false when it already existed, or mentor and mentee are the same person
     */
    public @NotNull CompletableFuture<Boolean> add(@NotNull UUID mentor, @NotNull UUID mentee,
                                                   @NotNull Optional<UUID> by) {
        if (mentor.equals(mentee)) {
            return CompletableFuture.completedFuture(false);
        }
        return async("add a mentorship", () -> this.store.add(mentor, mentee, by.orElse(null), this.clock.instant()));
    }

    /** @return whether there was one to remove */
    public @NotNull CompletableFuture<Boolean> remove(@NotNull UUID mentor, @NotNull UUID mentee) {
        return async("remove a mentorship", () -> this.store.remove(mentor, mentee));
    }

    public @NotNull CompletableFuture<List<MentorshipEntry>> list() {
        return async("list mentorships", this.store::all);
    }

    private <T> @NotNull CompletableFuture<T> async(@NotNull String what, @NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.dbExecutor).whenComplete((result, thrown) -> {
            if (thrown != null) {
                Throwable cause = thrown instanceof CompletionException && thrown.getCause() != null
                        ? thrown.getCause() : thrown;
                this.logger.log(Level.SEVERE, "Could not " + what + ".", cause);
            }
        });
    }
}
